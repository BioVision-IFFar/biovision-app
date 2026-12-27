package br.edu.iffar.biovision.data.local.media

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.data.local.audio.AudioFileDecoder
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sin

class SharedMediaTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun androidResolvesBioVisionForEachSupportedMediaKind() {
        listOf("image/jpeg", "video/mp4", "audio/mpeg", "audio/wav", "audio/mp4", "audio/ogg", "audio/flac").forEach { type ->
            val intent = Intent(Intent.ACTION_SEND).setType(type).setPackage(context.packageName)
            assertEquals(type, "br.edu.iffar.biovision.MainActivity",
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.name)
        }
        assertNull(context.packageManager.resolveActivity(Intent(Intent.ACTION_SEND).setType("text/plain")
            .setPackage(context.packageName), PackageManager.MATCH_DEFAULT_ONLY))
    }

    @Test fun streamAndClipDataAreRoutedByKindWithStableRequestId() {
        val uri = Uri.parse("content://example.provider/shared/1")
        listOf("image/jpeg" to SharedMediaKind.Photo, "video/mp4" to SharedMediaKind.Video, "audio/mpeg" to SharedMediaKind.Audio)
            .forEach { (type, kind) ->
                val intent = Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri)
                val request = SharedMediaRequest.fromIntent(intent, "stable-id")!!
                assertEquals(uri, request.uri)
                assertEquals(kind, request.kind)
                assertEquals("stable-id", request.id)
                intent.removeExtra(Intent.EXTRA_STREAM)
                intent.clipData = ClipData.newRawUri("audio", uri)
                assertEquals(uri, SharedMediaRequest.fromIntent(intent)!!.uri)
            }
    }

    @Test fun missingAndUnsafeStreamsAreRejected() {
        listOf(Intent(Intent.ACTION_SEND).setType("video/mp4"),
            Intent(Intent.ACTION_SEND).setType("audio/mpeg").putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///private/file.mp3")))
            .forEach { intent ->
                assertTrue(runCatching { SharedMediaRequest.fromIntent(intent) }.isFailure)
            }
        assertNull(SharedMediaRequest.fromIntent(Intent(Intent.ACTION_MAIN)))
    }

    @Test fun stereo44100WavIsDecodedToMono48000AndPaddedForBirdNet() = runBlocking {
        val source = makeWav(context, 44100, 2, 2, tone = true)
        val uri = insert(context, source, "audio/wav")
        val output = File.createTempFile("decoded_audio_", ".wav", context.cacheDir)
        var windows = 0
        try {
            val seconds = AudioFileDecoder.decodeShared(context, uri, output) { samples, _ ->
                windows++
                assertEquals(144000, samples.size)
                assertTrue(samples.any { it > 0.1f })
                assertTrue(samples.max() < 0.3f)
            }
            assertEquals(1, windows)
            assertTrue(seconds in 1..2)
            val header = ByteBuffer.wrap(output.readBytes(), 0, 44).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(1, header.getShort(22).toInt())
            assertEquals(48000, header.getInt(24))
            assertTrue(output.length() in 190000..194000)
        } finally { context.contentResolver.delete(uri, null, null); source.delete(); output.delete() }
    }

    @Test fun mp3IsDecodedIntoAnExportableWav() = runBlocking {
        val source = File(context.getExternalFilesDir(null), "share-tests/bear.mp3")
        assertTrue("Prepare the official Media3 MP3 fixture", source.isFile)
        val uri = insert(context, source, "audio/mpeg")
        val output = File.createTempFile("decoded_mp3_", ".wav", context.cacheDir)
        var windows = 0
        try {
            AudioFileDecoder.decodeShared(context, uri, output) { samples, _ ->
                windows++
                assertEquals(144000, samples.size)
            }
            assertTrue(windows > 0)
            assertTrue(output.length() > 44)
            assertEquals("RIFF", output.inputStream().use { String(it.readNBytes(4), Charsets.US_ASCII) })
        } finally { context.contentResolver.delete(uri, null, null); output.delete() }
    }

    @Test fun invalidAudioDoesNotLeaveAPartialWav() = runBlocking {
        val source = File.createTempFile("invalid_audio_", ".mp3", context.cacheDir).apply { writeText("not audio") }
        val uri = insert(context, source, "audio/mpeg")
        val output = File.createTempFile("invalid_output_", ".wav", context.cacheDir)
        try {
            assertTrue(runCatching { AudioFileDecoder.decodeShared(context, uri, output) { _, _ -> } }.isFailure)
            assertFalse(output.exists())
        } finally { context.contentResolver.delete(uri, null, null); source.delete(); output.delete() }
    }

    companion object {
        internal fun insert(context: Context, source: File, type: String): Uri {
            val collection = when {
                type.startsWith("image/") -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                type.startsWith("video/") -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }
            val uri = requireNotNull(context.contentResolver.insert(collection, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "share_test_${System.nanoTime()}.${source.extension}")
                put(MediaStore.MediaColumns.MIME_TYPE, type)
            }))
            context.contentResolver.openOutputStream(uri)!!.use { out -> source.inputStream().use { it.copyTo(out) } }
            return uri
        }

        internal fun makeWav(context: Context, rate: Int = 48000, channels: Int = 1, seconds: Int = 1, tone: Boolean = false): File {
            val samples = rate * seconds
            val length = samples * channels * 2
            val bytes = ByteBuffer.allocate(44 + length).order(ByteOrder.LITTLE_ENDIAN)
            bytes.put("RIFF".toByteArray()); bytes.putInt(36 + length); bytes.put("WAVEfmt ".toByteArray())
            bytes.putInt(16); bytes.putShort(1); bytes.putShort(channels.toShort()); bytes.putInt(rate)
            bytes.putInt(rate * channels * 2); bytes.putShort((channels * 2).toShort()); bytes.putShort(16)
            bytes.put("data".toByteArray()); bytes.putInt(length)
            repeat(samples) { index ->
                val value = if (tone) (sin(2 * Math.PI * 1000 * index / rate) * 8192).toInt().toShort() else 0.toShort()
                repeat(channels) { bytes.putShort(value) }
            }
            return File.createTempFile("share_audio_", ".wav", context.cacheDir).apply { writeBytes(bytes.array()) }
        }
    }
}
