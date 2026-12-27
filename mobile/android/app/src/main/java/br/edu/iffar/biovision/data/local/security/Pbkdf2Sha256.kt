package br.edu.iffar.biovision.data.local.security

import java.nio.ByteBuffer
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * PBKDF2-HMAC-SHA256 key derivation compatible across Android API 24-36 and standard JVM.
 * Uses platform SecretKeyFactory("PBKDF2WithHmacSHA256") when available (API 26+ / JVM)
 * and falls back to RFC 2898 over Mac("HmacSHA256") (available since Android API 1).
 */
object Pbkdf2Sha256 {
    const val ALGORITHM_NAME = "PBKDF2WithHmacSHA256"
    const val DEFAULT_ITERATIONS = 210_000
    const val MIN_ITERATIONS = 10_000
    const val SALT_BYTES = 16
    const val KEY_BYTES = 32
    private val secureRandom = SecureRandom()

    fun generateSalt(): ByteArray = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)

    fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int = DEFAULT_ITERATIONS,
        keyLengthBytes: Int = KEY_BYTES
    ): ByteArray {
        require(password.isNotEmpty()) { "A senha não pode estar vazia." }
        require(salt.isNotEmpty()) { "O salt não pode estar vazio." }
        require(iterations > 0) { "Número de iterações inválido." }
        require(keyLengthBytes > 0) { "Tamanho de chave inválido." }

        return try {
            val factory = SecretKeyFactory.getInstance(ALGORITHM_NAME)
            val spec = PBEKeySpec(password, salt, iterations, keyLengthBytes * 8)
            try {
                factory.generateSecret(spec).encoded
            } finally {
                spec.clearPassword()
            }
        } catch (_: NoSuchAlgorithmException) {
            deriveWithHmacSha256(String(password).toByteArray(Charsets.UTF_8), salt, iterations, keyLengthBytes)
        }
    }

    internal fun deriveWithHmacSha256(
        passwordBytes: ByteArray,
        salt: ByteArray,
        iterations: Int,
        keyLengthBytes: Int
    ): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(passwordBytes, "HmacSHA256"))
        val hashLen = mac.macLength
        val blockCount = (keyLengthBytes + hashLen - 1) / hashLen
        val derived = ByteArray(blockCount * hashLen)
        val intBuf = ByteBuffer.allocate(4)

        for (block in 1..blockCount) {
            intBuf.clear()
            intBuf.putInt(block)
            mac.reset()
            mac.update(salt)
            mac.update(intBuf.array())
            var u = mac.doFinal()
            val t = u.copyOf()
            for (iter in 2..iterations) {
                mac.reset()
                u = mac.doFinal(u)
                for (j in t.indices) {
                    t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
                }
            }
            System.arraycopy(t, 0, derived, (block - 1) * hashLen, hashLen)
        }
        return derived.copyOf(keyLengthBytes)
    }
}
