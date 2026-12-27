package br.edu.iffar.biovision.data.local.audio

import java.io.File
import java.io.RandomAccessFile

internal class WavRecorder(private val file: File, private val sampleRate: Int) {
    private val output = RandomAccessFile(file, "rw")
    private var dataLength = 0L
    fun start() { output.setLength(0); output.write(ByteArray(44)) }
    fun write(samples: ShortArray, count: Int) {
        val bytes = ByteArray(count * 2)
        for (index in 0 until count) {
            val value = samples[index].toInt()
            bytes[index * 2] = (value and 0xff).toByte()
            bytes[index * 2 + 1] = ((value shr 8) and 0xff).toByte()
        }
        output.write(bytes)
        dataLength += bytes.size
    }
    fun finish() {
        require(dataLength <= 0xffffffffL - 36) { "Áudio grande demais para salvar em WAV." }
        output.seek(0)
        output.writeBytes("RIFF"); writeIntLE((36 + dataLength).toInt())
        output.writeBytes("WAVEfmt "); writeIntLE(16)
        writeShortLE(1); writeShortLE(1); writeIntLE(sampleRate)
        writeIntLE(sampleRate * 2); writeShortLE(2); writeShortLE(16)
        output.writeBytes("data"); writeIntLE(dataLength.toInt())
        output.close()
    }
    fun abort() { runCatching { output.close() } }
    private fun writeIntLE(value: Int) {
        repeat(4) { output.write((value ushr (it * 8)) and 0xff) }
    }
    private fun writeShortLE(value: Int) {
        output.write(value and 0xff); output.write((value ushr 8) and 0xff)
    }
}
