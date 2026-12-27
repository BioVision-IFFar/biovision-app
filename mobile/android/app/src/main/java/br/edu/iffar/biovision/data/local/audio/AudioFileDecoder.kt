package br.edu.iffar.biovision.data.local.audio

import android.content.Context
import android.net.Uri
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.SystemClock
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@androidx.annotation.OptIn(UnstableApi::class)
internal object AudioFileDecoder {
    const val SAMPLE_RATE = 48_000
    const val WINDOW_SAMPLES = SAMPLE_RATE * 3

    suspend fun decodeShared(context: Context, uri: Uri, wav: File,
                             onWindow: suspend (FloatArray, Int) -> Unit): Int = withContext(Dispatchers.IO) {
        val source = File.createTempFile("shared_audio_", ".media", context.cacheDir)
        try {
            (context.contentResolver.openInputStream(uri) ?: error("Não foi possível abrir este áudio.")).use { input ->
                source.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        output.write(buffer, 0, size)
                    }
                }
            }
            require(source.length() > 0) { "O áudio está vazio." }
            decode(source, wav, onWindow)
        } catch (error: Exception) {
            wav.delete()
            throw error
        } finally { source.delete() }
    }

    private suspend fun decode(source: File, wav: File, onWindow: suspend (FloatArray, Int) -> Unit): Int {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        val writer = WavRecorder(wav, SAMPLE_RATE)
        val windows = Windows(writer, onWindow)
        val sonic = SonicAudioProcessor()
        try {
            extractor.setDataSource(source.absolutePath)
            val track = (0 until extractor.trackCount).firstOrNull {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: error("Este arquivo não contém áudio compatível.")
            val format = extractor.getTrackFormat(track)
            extractor.selectTrack(track)
            val decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = decoder
            decoder.configure(format, null, null, 0)
            decoder.start()
            writer.start()
            var outputFormat = format
            var configured = false
            fun configure(output: MediaFormat) {
                val encoding = if (output.containsKey(MediaFormat.KEY_PCM_ENCODING)) output.getInteger(MediaFormat.KEY_PCM_ENCODING)
                    else AudioFormat.ENCODING_PCM_16BIT
                require(encoding in listOf(AudioFormat.ENCODING_PCM_16BIT, AudioFormat.ENCODING_PCM_FLOAT)) {
                    "Formato PCM deste áudio não suportado."
                }
                sonic.setOutputSampleRateHz(SAMPLE_RATE)
                sonic.configure(AudioProcessor.AudioFormat(output.getInteger(MediaFormat.KEY_SAMPLE_RATE), 1, AudioFormat.ENCODING_PCM_16BIT))
                sonic.flush()
                configured = true
                outputFormat = output
            }
            var inputEnded = false
            var outputEnded = false
            var lastProgress = SystemClock.elapsedRealtime()
            val info = MediaCodec.BufferInfo()
            while (!outputEnded) {
                currentCoroutineContext().ensureActive()
                if (!inputEnded) {
                    val index = decoder.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = checkNotNull(decoder.getInputBuffer(index)).apply { clear() }
                        val size = extractor.readSampleData(buffer, 0)
                        if (size < 0) {
                            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEnded = true
                        } else {
                            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        lastProgress = SystemClock.elapsedRealtime()
                    }
                }
                val index = decoder.dequeueOutputBuffer(info, 10_000)
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    configure(decoder.outputFormat)
                    lastProgress = SystemClock.elapsedRealtime()
                } else if (index >= 0) {
                    try {
                        if (!configured) configure(decoder.outputFormat)
                        if (info.size > 0) {
                            val buffer = checkNotNull(decoder.getOutputBuffer(index)).apply {
                                position(info.offset); limit(info.offset + info.size); order(ByteOrder.nativeOrder())
                            }
                            val channels = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            require(channels > 0)
                            val floating = outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                                outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                            val frameBytes = channels * if (floating) 4 else 2
                            val mono = ByteBuffer.allocateDirect(buffer.remaining() / frameBytes * 2).order(ByteOrder.nativeOrder())
                            while (buffer.remaining() >= frameBytes) {
                                var sum = 0f
                                repeat(channels) { sum += if (floating) buffer.float else buffer.short / 32768f }
                                mono.putShort(((sum / channels).coerceIn(-1f, 1f) * 32767).toInt().toShort())
                            }
                            mono.flip()
                            if (sonic.isActive) {
                                sonic.queueInput(mono)
                                windows.accept(sonic.output)
                            } else windows.accept(mono)
                        }
                        outputEnded = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    } finally { decoder.releaseOutputBuffer(index, false) }
                    lastProgress = SystemClock.elapsedRealtime()
                }
                check(SystemClock.elapsedRealtime() - lastProgress < 10_000) { "O decodificador não conseguiu concluir este áudio." }
            }
            if (configured && sonic.isActive) {
                sonic.queueEndOfStream()
                windows.accept(sonic.output)
            }
            windows.finish()
            writer.finish()
            return windows.seconds
        } catch (error: Exception) {
            writer.abort()
            wav.delete()
            throw error
        } finally {
            runCatching { codec?.stop() }
            codec?.release()
            extractor.release()
            sonic.reset()
        }
    }

    private class Windows(val writer: WavRecorder, val onWindow: suspend (FloatArray, Int) -> Unit) {
        val samples = ShortArray(WINDOW_SAMPLES)
        var size = 0
        var total = 0L
        val seconds get() = (total / SAMPLE_RATE).toInt()
        suspend fun accept(buffer: ByteBuffer) {
            buffer.order(ByteOrder.nativeOrder())
            while (buffer.remaining() >= 2) {
                samples[size++] = buffer.short
                total++
                if (size == samples.size) emit()
            }
        }
        private suspend fun emit() {
            currentCoroutineContext().ensureActive()
            writer.write(samples, size)
            val normalized = FloatArray(WINDOW_SAMPLES)
            for (index in 0 until size) normalized[index] = samples[index] / 32768f
            onWindow(normalized, seconds)
            size = 0
        }
        suspend fun finish() {
            require(total > 0) { "O áudio não contém amostras válidas." }
            if (size > 0) emit()
        }
    }
}
