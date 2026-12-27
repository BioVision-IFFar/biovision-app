package br.edu.iffar.biovision.data.local.security

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/**
 * Atomic encrypted file reader/writer.
 * Writes ciphertext to a temporary sibling file, fsyncs it, and atomically replaces the target.
 */
class EncryptedFileStore(private val crypto: LocalCrypto) {

    @Throws(IOException::class)
    fun writeText(file: File, text: String, aad: String) {
        writeBytes(file, text.toByteArray(Charsets.UTF_8), aad)
    }

    @Throws(IOException::class)
    fun writeBytes(file: File, plaintext: ByteArray, aad: String) {
        val encrypted = crypto.encrypt(plaintext, aad.toByteArray(Charsets.UTF_8))
        atomicWriteRaw(file, encrypted)
    }

    @Throws(IOException::class)
    fun readText(file: File, aad: String, allowLegacyPlaintext: Boolean = true): String? =
        readBytes(file, aad, allowLegacyPlaintext)?.toString(Charsets.UTF_8)

    @Throws(IOException::class)
    fun readBytes(file: File, aad: String, allowLegacyPlaintext: Boolean = true): ByteArray? {
        if (!file.isFile) return null
        val raw = file.readBytes()
        if (raw.isEmpty()) return ByteArray(0)
        return if (crypto.isEncrypted(raw)) {
            crypto.decrypt(raw, aad.toByteArray(Charsets.UTF_8))
        } else if (allowLegacyPlaintext) {
            raw
        } else {
            throw LocalCryptoException("Arquivo ${file.name} não está no formato criptografado esperado.")
        }
    }

    companion object {
        @Throws(IOException::class)
        fun atomicWriteRaw(target: File, data: ByteArray) {
            val parent = target.parentFile
            if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
                throw IOException("Não foi possível criar diretório: ${parent.absolutePath}")
            }
            val temp = File(parent ?: File("."), ".${target.name}.${UUID.randomUUID()}.tmp")
            try {
                FileOutputStream(temp).use { fos ->
                    fos.write(data)
                    fos.flush()
                    runCatching { fos.fd.sync() }
                }
                atomicReplace(temp, target)
            } catch (e: Exception) {
                temp.delete()
                if (e is IOException) throw e
                throw IOException("Falha ao gravar arquivo atomicamente: ${target.name}", e)
            }
        }

        @Throws(IOException::class)
        fun atomicReplace(temp: File, target: File) {
            if (temp.renameTo(target)) return
            // Fallback for filesystems where renameTo fails when target exists (e.g., Windows JVM tests).
            val backup = File(target.parentFile, ".${target.name}.${UUID.randomUUID()}.bak")
            val hadTarget = target.exists()
            if (hadTarget && !target.renameTo(backup)) {
                throw IOException("Não foi possível substituir arquivo de destino: ${target.name}")
            }
            if (temp.renameTo(target)) {
                if (hadTarget) backup.delete()
                return
            }
            if (hadTarget) {
                backup.renameTo(target)
            }
            throw IOException("Não foi possível mover arquivo temporário para ${target.name}")
        }
    }
}
