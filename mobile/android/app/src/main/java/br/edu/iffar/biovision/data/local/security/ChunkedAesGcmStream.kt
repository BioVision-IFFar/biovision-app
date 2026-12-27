package br.edu.iffar.biovision.data.local.security

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Streaming authenticated encryption using chunked AES-256-GCM ("BVC1").
 * Uses O(chunkSize) constant memory so large video/audio files can be encrypted/decrypted safely.
 *
 * Wire format:
 * - Header: [4B magic "BVC1"][1B version=1][4B chunkSize][8B noncePrefix]
 * - Chunks: repeated [4B ciphertextLen][ciphertext + 16B GCM tag]
 *   Each chunk derives IV = noncePrefix (8B) || chunkIndex (4B BE)
 *   Each chunk binds AAD = streamAad || chunkIndex (4B BE) || finalFlag (1B: 1 if last else 0)
 */
object ChunkedAesGcmStream {
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private val MAGIC = byteArrayOf(0x42, 0x56, 0x43, 0x31) // "BVC1"
    private const val FORMAT_VERSION: Byte = 1
    private const val NONCE_PREFIX_BYTES = 8
    private const val TAG_LENGTH_BITS = 128
    private const val TAG_LENGTH_BYTES = TAG_LENGTH_BITS / 8
    const val DEFAULT_CHUNK_SIZE = 64 * 1024
    private const val MAX_ALLOWED_CHUNK_SIZE = 4 * 1024 * 1024
    private val secureRandom = SecureRandom()

    @Throws(LocalCryptoException::class)
    fun encrypt(
        keyBytes: ByteArray,
        input: InputStream,
        output: OutputStream,
        aad: ByteArray = ByteArray(0),
        chunkSize: Int = DEFAULT_CHUNK_SIZE
    ) {
        require(keyBytes.size == 32) { "AES-256 requer chave de 32 bytes." }
        require(chunkSize in 1024..MAX_ALLOWED_CHUNK_SIZE) { "Tamanho de bloco inválido: $chunkSize." }
        val key: SecretKey = SecretKeySpec(keyBytes.copyOf(), "AES")
        val noncePrefix = ByteArray(NONCE_PREFIX_BYTES).also(secureRandom::nextBytes)
        val dataOut = DataOutputStream(output)
        try {
            dataOut.write(MAGIC)
            dataOut.writeByte(FORMAT_VERSION.toInt())
            dataOut.writeInt(chunkSize)
            dataOut.write(noncePrefix)

            val currentBuf = ByteArray(chunkSize)
            val nextBuf = ByteArray(chunkSize)
            var currentLen = readFullyUpTo(input, currentBuf)
            var chunkIndex = 0

            if (currentLen == 0) {
                // Authenticate empty files as a single empty final chunk.
                writeEncryptedChunk(dataOut, key, noncePrefix, 0, currentBuf, 0, isFinal = true, aad = aad)
                dataOut.flush()
                return
            }

            while (currentLen > 0) {
                val nextLen = readFullyUpTo(input, nextBuf)
                val isFinal = nextLen == 0
                writeEncryptedChunk(dataOut, key, noncePrefix, chunkIndex, currentBuf, currentLen, isFinal, aad)
                if (isFinal) break
                if (chunkIndex == Int.MAX_VALUE) {
                    throw LocalCryptoException("Arquivo excede o limite máximo de blocos suportado.")
                }
                chunkIndex++
                System.arraycopy(nextBuf, 0, currentBuf, 0, nextLen)
                currentLen = nextLen
            }
            dataOut.flush()
        } catch (e: LocalCryptoException) {
            throw e
        } catch (e: GeneralSecurityException) {
            throw LocalCryptoException("Falha ao criptografar fluxo de mídia.", e)
        }
    }

    @Throws(LocalCryptoException::class)
    fun decrypt(
        keyBytes: ByteArray,
        input: InputStream,
        output: OutputStream,
        aad: ByteArray = ByteArray(0)
    ) {
        require(keyBytes.size == 32) { "AES-256 requer chave de 32 bytes." }
        val key: SecretKey = SecretKeySpec(keyBytes.copyOf(), "AES")
        val dataIn = DataInputStream(input)
        try {
            val magic = ByteArray(MAGIC.size)
            dataIn.readFully(magic)
            if (!magic.contentEquals(MAGIC)) {
                throw LocalCryptoException("Assinatura do fluxo criptografado inválida.")
            }
            val version = dataIn.readByte()
            if (version != FORMAT_VERSION) {
                throw LocalCryptoException("Versão do fluxo criptografado não suportada: $version.")
            }
            val chunkSize = dataIn.readInt()
            if (chunkSize !in 1024..MAX_ALLOWED_CHUNK_SIZE) {
                throw LocalCryptoException("Tamanho de bloco inválido no cabeçalho: $chunkSize.")
            }
            val noncePrefix = ByteArray(NONCE_PREFIX_BYTES)
            dataIn.readFully(noncePrefix)

            val maxCipherChunkLen = chunkSize + TAG_LENGTH_BYTES
            var chunkIndex = 0
            var sawFinalChunk = false

            while (!sawFinalChunk) {
                val cipherLen = try {
                    dataIn.readInt()
                } catch (e: EOFException) {
                    throw LocalCryptoException("Fluxo criptografado truncado antes do bloco final.", e)
                }
                if (cipherLen < TAG_LENGTH_BYTES || cipherLen > maxCipherChunkLen) {
                    throw LocalCryptoException("Tamanho de bloco cifrado inválido: $cipherLen.")
                }
                val cipherBytes = ByteArray(cipherLen)
                try {
                    dataIn.readFully(cipherBytes)
                } catch (e: EOFException) {
                    throw LocalCryptoException("Bloco cifrado incompleto no fluxo.", e)
                }

                // Peek if this is the last chunk by attempting non-final first only when more bytes might follow.
                // Better: try non-final; if auth fails, try final (or peek 1 byte with PushbackInputStream).
                // Since DataInputStream does not support peek, try final if EOF or try non-final and fallback to final.
                val iv = buildChunkIv(noncePrefix, chunkIndex)
                val decryptedFinal = tryDecryptChunk(key, iv, cipherBytes, chunkIndex, isFinal = true, aad = aad)
                if (decryptedFinal != null) {
                    if (decryptedFinal.isNotEmpty()) {
                        output.write(decryptedFinal)
                    }
                    sawFinalChunk = true
                } else {
                    val decryptedIntermediate = tryDecryptChunk(key, iv, cipherBytes, chunkIndex, isFinal = false, aad = aad)
                        ?: throw LocalCryptoException("Falha de autenticação no bloco $chunkIndex do fluxo.")
                    output.write(decryptedIntermediate)
                    if (chunkIndex == Int.MAX_VALUE) {
                        throw LocalCryptoException("Limite de blocos excedido na descriptografia.")
                    }
                    chunkIndex++
                }
            }

            if (dataIn.read() != -1) {
                throw LocalCryptoException("Dados inesperados após o bloco final autenticado.")
            }
            output.flush()
        } catch (e: LocalCryptoException) {
            throw e
        } catch (e: EOFException) {
            throw LocalCryptoException("Cabeçalho do fluxo criptografado incompleto.", e)
        } catch (e: GeneralSecurityException) {
            throw LocalCryptoException("Falha ao descriptografar fluxo de mídia.", e)
        }
    }

    private fun writeEncryptedChunk(
        out: DataOutputStream,
        key: SecretKey,
        noncePrefix: ByteArray,
        chunkIndex: Int,
        plaintext: ByteArray,
        length: Int,
        isFinal: Boolean,
        aad: ByteArray
    ) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, buildChunkIv(noncePrefix, chunkIndex)))
        cipher.updateAAD(buildChunkAad(aad, chunkIndex, isFinal))
        val encrypted = cipher.doFinal(plaintext, 0, length)
        out.writeInt(encrypted.size)
        out.write(encrypted)
    }

    private fun tryDecryptChunk(
        key: SecretKey,
        iv: ByteArray,
        ciphertext: ByteArray,
        chunkIndex: Int,
        isFinal: Boolean,
        aad: ByteArray
    ): ByteArray? = try {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        cipher.updateAAD(buildChunkAad(aad, chunkIndex, isFinal))
        cipher.doFinal(ciphertext)
    } catch (_: GeneralSecurityException) {
        null
    }

    private fun buildChunkIv(noncePrefix: ByteArray, chunkIndex: Int): ByteArray =
        ByteBuffer.allocate(NONCE_PREFIX_BYTES + 4)
            .put(noncePrefix)
            .putInt(chunkIndex)
            .array()

    private fun buildChunkAad(streamAad: ByteArray, chunkIndex: Int, isFinal: Boolean): ByteArray =
        ByteBuffer.allocate(streamAad.size + 5)
            .put(streamAad)
            .putInt(chunkIndex)
            .put(if (isFinal) 1.toByte() else 0.toByte())
            .array()

    private fun readFullyUpTo(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read < 0) break
            total += read
        }
        return total
    }
}
