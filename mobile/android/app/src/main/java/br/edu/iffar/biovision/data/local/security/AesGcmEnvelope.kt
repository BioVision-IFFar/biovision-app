package br.edu.iffar.biovision.data.local.security

import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Authenticated AES-256-GCM binary envelope ("BVE1"):
 * [4B magic "BVE1"][1B version=1][1B ivLen=12][12B IV][ciphertext + 16B GCM tag]
 */
object AesGcmEnvelope {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private val MAGIC = byteArrayOf(0x42, 0x56, 0x45, 0x31) // "BVE1"
    private const val FORMAT_VERSION: Byte = 1
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128
    private const val TAG_LENGTH_BYTES = TAG_LENGTH_BITS / 8
    private const val HEADER_SIZE = 4 + 1 + 1
    private val secureRandom = SecureRandom()

    fun isEnvelope(data: ByteArray): Boolean {
        if (data.size < HEADER_SIZE + IV_LENGTH_BYTES + TAG_LENGTH_BYTES) return false
        for (i in MAGIC.indices) {
            if (data[i] != MAGIC[i]) return false
        }
        return data[4] == FORMAT_VERSION && (data[5].toInt() and 0xFF) == IV_LENGTH_BYTES
    }

    @Throws(LocalCryptoException::class)
    fun encrypt(key: SecretKey, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            val iv: ByteArray
            if (key.encoded == null) {
                // Hardware/TEE AndroidKeyStore keys require provider-generated randomized IVs.
                cipher.init(Cipher.ENCRYPT_MODE, key)
                iv = cipher.iv
                    ?: throw LocalCryptoException("Provedor Keystore não gerou IV para AES-GCM.")
            } else {
                iv = ByteArray(IV_LENGTH_BYTES).also(secureRandom::nextBytes)
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            }
            if (iv.size != IV_LENGTH_BYTES) {
                throw LocalCryptoException("Tamanho de IV inesperado: ${iv.size} bytes.")
            }
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad)
            }
            val encrypted = cipher.doFinal(plaintext)
            val output = ByteArray(HEADER_SIZE + iv.size + encrypted.size)
            System.arraycopy(MAGIC, 0, output, 0, MAGIC.size)
            output[4] = FORMAT_VERSION
            output[5] = iv.size.toByte()
            System.arraycopy(iv, 0, output, HEADER_SIZE, iv.size)
            System.arraycopy(encrypted, 0, output, HEADER_SIZE + iv.size, encrypted.size)
            return output
        } catch (e: LocalCryptoException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw LocalCryptoException("Falha ao criptografar dados locais.", e)
        }
    }

    @Throws(LocalCryptoException::class)
    fun decrypt(key: SecretKey, envelope: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        if (envelope.size < HEADER_SIZE + IV_LENGTH_BYTES + TAG_LENGTH_BYTES) {
            throw LocalCryptoException("Envelope criptografado inválido ou truncado.")
        }
        for (i in MAGIC.indices) {
            if (envelope[i] != MAGIC[i]) {
                throw LocalCryptoException("Assinatura do envelope criptografado inválida.")
            }
        }
        val version = envelope[4]
        if (version != FORMAT_VERSION) {
            throw LocalCryptoException("Versão do envelope criptografado não suportada: $version.")
        }
        val ivLength = envelope[5].toInt() and 0xFF
        if (ivLength != IV_LENGTH_BYTES || envelope.size < HEADER_SIZE + ivLength + TAG_LENGTH_BYTES) {
            throw LocalCryptoException("Cabeçalho de IV inválido no envelope criptografado.")
        }
        try {
            val iv = envelope.copyOfRange(HEADER_SIZE, HEADER_SIZE + ivLength)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
            if (aad.isNotEmpty()) {
                cipher.updateAAD(aad)
            }
            return cipher.doFinal(envelope, HEADER_SIZE + ivLength, envelope.size - HEADER_SIZE - ivLength)
        } catch (e: GeneralSecurityException) {
            throw LocalCryptoException("Falha na autenticação ou descriptografia dos dados.", e)
        }
    }
}

/**
 * Software AES-256-GCM LocalCrypto backed by a raw 32-byte key (used for password-derived backup
 * keys and deterministic JVM unit tests exercising the exact same AesGcmEnvelope implementation).
 */
class SoftwareAesGcmCrypto(keyBytes: ByteArray) : LocalCrypto {
    private val secretKey: SecretKey

    init {
        require(keyBytes.size == 32) { "AES-256 requer chave de 32 bytes (recebido ${keyBytes.size})." }
        secretKey = SecretKeySpec(keyBytes.copyOf(), "AES")
    }

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray =
        AesGcmEnvelope.encrypt(secretKey, plaintext, aad)

    override fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray =
        AesGcmEnvelope.decrypt(secretKey, ciphertext, aad)

    companion object {
        fun withRandomKey(): SoftwareAesGcmCrypto {
            val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
            return SoftwareAesGcmCrypto(bytes)
        }
    }
}
