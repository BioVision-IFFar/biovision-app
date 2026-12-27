package br.edu.iffar.biovision.data.local.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AesGcmEnvelopeTest {

    @Test
    fun roundTripEncryptsAndDecryptsWithAndWithoutAad() {
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val plaintext = "Tucano-toco · Ramphastos toco · São Paulo".toByteArray(Charsets.UTF_8)
        val aad = "catalogo/user_species_discoveries".toByteArray(Charsets.UTF_8)

        val encryptedWithAad = crypto.encrypt(plaintext, aad)
        assertTrue(AesGcmEnvelope.isEnvelope(encryptedWithAad))
        assertFalse(encryptedWithAad.toString(Charsets.UTF_8).contains("Ramphastos"))
        assertArrayEquals(plaintext, crypto.decrypt(encryptedWithAad, aad))

        val encryptedNoAad = crypto.encrypt(plaintext)
        assertArrayEquals(plaintext, crypto.decrypt(encryptedNoAad))

        val emptyEncrypted = crypto.encrypt(ByteArray(0), aad)
        assertEquals(0, crypto.decrypt(emptyEncrypted, aad).size)
    }

    @Test
    fun samePlaintextUsesUniqueRandomIvEachTime() {
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val plaintext = "same secret payload".toByteArray(Charsets.UTF_8)
        val first = crypto.encrypt(plaintext)
        val second = crypto.encrypt(plaintext)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plaintext, crypto.decrypt(first))
        assertArrayEquals(plaintext, crypto.decrypt(second))
    }

    @Test
    fun rejectsTamperedCiphertextWrongAadAndWrongKey() {
        val cryptoA = SoftwareAesGcmCrypto.withRandomKey()
        val cryptoB = SoftwareAesGcmCrypto.withRandomKey()
        val plaintext = """{"name":"Maria"}""".toByteArray(Charsets.UTF_8)
        val aad = "catalogo/user_settings".toByteArray(Charsets.UTF_8)
        val encrypted = cryptoA.encrypt(plaintext, aad)

        // Wrong AAD
        assertThrows(LocalCryptoException::class.java) {
            cryptoA.decrypt(encrypted, "catalogo/other".toByteArray(Charsets.UTF_8))
        }

        // Wrong key
        assertThrows(LocalCryptoException::class.java) {
            cryptoB.decrypt(encrypted, aad)
        }

        // Bit-flipped ciphertext
        val tampered = encrypted.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0x01).toByte()
        assertThrows(LocalCryptoException::class.java) {
            cryptoA.decrypt(tampered, aad)
        }

        // Plaintext JSON is not recognized as envelope
        assertFalse(AesGcmEnvelope.isEnvelope(plaintext))
    }
}
