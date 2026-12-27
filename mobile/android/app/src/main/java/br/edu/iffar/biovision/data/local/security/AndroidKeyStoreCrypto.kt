package br.edu.iffar.biovision.data.local.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Production LocalCrypto backed by AndroidKeyStore (AES-256-GCM, API 24+).
 * Key material never leaves the Android Keystore TEE/system boundary.
 */
class AndroidKeyStoreCrypto(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : LocalCrypto {

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(keyAlias, null) as? SecretKey
            if (existing != null) return existing

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
            generator.init(spec)
            return generator.generateKey()
        } catch (e: GeneralSecurityException) {
            throw LocalCryptoException("Não foi possível acessar a chave local no Android Keystore.", e)
        } catch (e: Exception) {
            throw LocalCryptoException("Erro inesperado ao inicializar Android Keystore.", e)
        }
    }

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray =
        AesGcmEnvelope.encrypt(getOrCreateKey(), plaintext, aad)

    override fun decrypt(ciphertext: ByteArray, aad: ByteArray): ByteArray =
        AesGcmEnvelope.decrypt(getOrCreateKey(), ciphertext, aad)

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "biovision_local_master_key_v1"
    }
}
