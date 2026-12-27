package br.edu.iffar.biovision.data.local.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class Pbkdf2Sha256Test {

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    @Test
    fun matchesStandardPbkdf2HmacSha256Vectors() {
        // Known PBKDF2-HMAC-SHA256 test vectors (RFC 7914 / OpenSSL / Python hashlib.pbkdf2_hmac)
        val c1 = Pbkdf2Sha256.deriveKey("password".toCharArray(), "salt".toByteArray(), iterations = 1, keyLengthBytes = 32)
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", c1.toHex())

        val c2 = Pbkdf2Sha256.deriveKey("password".toCharArray(), "salt".toByteArray(), iterations = 2, keyLengthBytes = 32)
        assertEquals("ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43", c2.toHex())

        val c4096 = Pbkdf2Sha256.deriveKey("password".toCharArray(), "salt".toByteArray(), iterations = 4096, keyLengthBytes = 32)
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", c4096.toHex())
    }

    @Test
    fun fallbackRfc2898ImplementationMatchesPlatformSecretKeyFactory() {
        val password = "BioVision#2026!Offline"
        val salt = "0123456789abcdef".toByteArray(Charsets.UTF_8)

        for (keyLen in listOf(32, 40, 64)) {
            val platformDerived = Pbkdf2Sha256.deriveKey(password.toCharArray(), salt, iterations = 1024, keyLengthBytes = keyLen)
            val fallbackDerived = Pbkdf2Sha256.deriveWithHmacSha256(
                password.toByteArray(Charsets.UTF_8),
                salt,
                iterations = 1024,
                keyLengthBytes = keyLen
            )
            assertArrayEquals("Mismatch for keyLen=$keyLen", platformDerived, fallbackDerived)
        }
    }

    @Test
    fun generatedSaltsHaveExpectedLengthAndAreUnique() {
        val s1 = Pbkdf2Sha256.generateSalt()
        val s2 = Pbkdf2Sha256.generateSalt()
        assertEquals(Pbkdf2Sha256.SALT_BYTES, s1.size)
        assertEquals(Pbkdf2Sha256.SALT_BYTES, s2.size)
        assertFalse(s1.contentEquals(s2))
    }
}
