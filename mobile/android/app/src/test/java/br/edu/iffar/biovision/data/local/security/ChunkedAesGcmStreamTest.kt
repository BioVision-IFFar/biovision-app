package br.edu.iffar.biovision.data.local.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom

class ChunkedAesGcmStreamTest {

    private fun randomKey(): ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }

    @Test
    fun roundTripHandlesEmptySingleExactBoundaryAndMultiChunkStreams() {
        val key = randomKey()
        val aad = "backup:media/video_records/2026/12/sample.mp4".toByteArray(Charsets.UTF_8)
        val chunkSize = 2048

        for (size in listOf(0, 17, chunkSize, chunkSize * 3 + 511)) {
            val plaintext = ByteArray(size) { (it * 31 + 7).toByte() }
            val cipherOut = ByteArrayOutputStream()
            ChunkedAesGcmStream.encrypt(key, ByteArrayInputStream(plaintext), cipherOut, aad, chunkSize)

            val plainOut = ByteArrayOutputStream()
            ChunkedAesGcmStream.decrypt(key, ByteArrayInputStream(cipherOut.toByteArray()), plainOut, aad)
            assertArrayEquals("Mismatch for size=$size", plaintext, plainOut.toByteArray())
        }
    }

    @Test
    fun rejectsTruncationTamperingWrongKeyWrongAadAndTrailingBytes() {
        val key = randomKey()
        val wrongKey = randomKey()
        val aad = "backup:media/photo.jpg".toByteArray(Charsets.UTF_8)
        val plaintext = ByteArray(6000) { it.toByte() }

        val cipherOut = ByteArrayOutputStream()
        ChunkedAesGcmStream.encrypt(key, ByteArrayInputStream(plaintext), cipherOut, aad, chunkSize = 2048)
        val encrypted = cipherOut.toByteArray()

        // Wrong key
        assertThrows(LocalCryptoException::class.java) {
            ChunkedAesGcmStream.decrypt(wrongKey, ByteArrayInputStream(encrypted), ByteArrayOutputStream(), aad)
        }

        // Wrong AAD
        assertThrows(LocalCryptoException::class.java) {
            ChunkedAesGcmStream.decrypt(key, ByteArrayInputStream(encrypted), ByteArrayOutputStream(), "other".toByteArray())
        }

        // Truncation (drop last chunk completely)
        val truncated = encrypted.copyOf(encrypted.size - 1000)
        assertThrows(LocalCryptoException::class.java) {
            ChunkedAesGcmStream.decrypt(key, ByteArrayInputStream(truncated), ByteArrayOutputStream(), aad)
        }

        // Trailing garbage after final authenticated chunk
        val withTrailing = encrypted + byteArrayOf(0x00, 0x01)
        assertThrows(LocalCryptoException::class.java) {
            ChunkedAesGcmStream.decrypt(key, ByteArrayInputStream(withTrailing), ByteArrayOutputStream(), aad)
        }

        // Single bit flip in payload
        val tampered = encrypted.copyOf()
        tampered[40] = (tampered[40].toInt() xor 0xFF).toByte()
        assertThrows(LocalCryptoException::class.java) {
            ChunkedAesGcmStream.decrypt(key, ByteArrayInputStream(tampered), ByteArrayOutputStream(), aad)
        }
    }
}
