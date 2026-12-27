package br.edu.iffar.biovision.data.local.security

import java.io.IOException

class LocalCryptoException(message: String, cause: Throwable? = null) : IOException(message, cause)

interface LocalCrypto {
    @Throws(LocalCryptoException::class)
    fun encrypt(plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray

    @Throws(LocalCryptoException::class)
    fun decrypt(ciphertext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray

    fun isEncrypted(data: ByteArray): Boolean = AesGcmEnvelope.isEnvelope(data)
}

/**
 * No-op implementation reserved for legacy unit tests that explicitly verify plaintext sidecars.
 * Production repositories always receive AndroidKeyStoreCrypto via BioVisionStorage.
 */
object PassthroughLocalCrypto : LocalCrypto {
    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray = plaintext.copyOf()

    override fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray = ciphertext.copyOf()

    override fun isEncrypted(data: ByteArray): Boolean = false
}
