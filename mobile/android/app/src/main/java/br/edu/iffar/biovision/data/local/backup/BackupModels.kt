package br.edu.iffar.biovision.data.local.backup

import br.edu.iffar.biovision.data.local.air.AirCount
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import java.io.File
import java.io.IOException

enum class ImportMode {
    MERGE,
    REPLACE
}

data class BackupKdfInfo(
    val algorithm: String,
    val iterations: Int,
    val saltBase64: String
)

data class BackupCounts(
    val discoveries: Int = 0,
    val recognitionHistory: Int = 0,
    val photos: Int = 0,
    val videos: Int = 0,
    val audios: Int = 0
)

data class BackupEntryChecksum(
    val path: String,
    val sha256: String,
    val sizeBytes: Long
)

data class BackupManifest(
    val format: String = FORMAT_ID,
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersion: String = "1.0",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val protected: Boolean = false,
    val includesMedia: Boolean = false,
    val kdf: BackupKdfInfo? = null,
    val cipher: String? = null,
    val counts: BackupCounts = BackupCounts(),
    val entries: List<BackupEntryChecksum> = emptyList()
) {
    companion object {
        const val FORMAT_ID = "biovision-catalog-backup"
        const val CURRENT_FORMAT_VERSION = 1
        const val CURRENT_SCHEMA_VERSION = 1
        const val CIPHER_AES_256_GCM = "AES-256-GCM"
    }
}

data class BackupSettingsPayload(
    val name: String? = null,
    val language: String = "pt",
    val termsAccepted: Boolean = false,
    val termsRevision: String? = null,
    val termsAcceptedAtMillis: Long? = null,
    val airTutorialSeen: Boolean = false
)

data class BackupMediaRecord(
    val id: String,
    val kind: String, // "photo", "video", "audio"
    val relativeMediaPath: String,
    val relativeThumbPath: String? = null,
    val createdAt: Long,
    val locationName: String? = null,
    val photoRecognitions: List<PhotoRecognition> = emptyList(),
    val audioRecognitions: List<BirdNetRecognition> = emptyList(),
    val airCount: AirCount? = null
)

data class CatalogBackupPayload(
    val schemaVersion: Int = BackupManifest.CURRENT_SCHEMA_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: BackupSettingsPayload = BackupSettingsPayload(),
    val discoveries: List<UserSpeciesDiscovery> = emptyList(),
    val recognitionHistory: List<BirdNetRecognition> = emptyList(),
    val savedMedia: List<BackupMediaRecord> = emptyList()
)

data class BackupExportOptions(
    val includeMedia: Boolean = false,
    val password: CharArray? = null
)

data class BackupExportResult(
    val file: File,
    val manifest: BackupManifest,
    val totalBytes: Long
)

data class BackupInspection(
    val manifest: BackupManifest,
    val packageFile: File,
    val totalSizeBytes: Long
)

data class BackupImportResult(
    val mode: ImportMode,
    val discoveriesCount: Int,
    val recognitionHistoryCount: Int,
    val importedMediaCount: Int,
    val settingsRestored: Boolean
)

class BackupValidationException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Pure Kotlin RFC 4648 Base64 codec compatible with Android API 24+ and standard JVM unit tests.
 */
internal object Base64Compat {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val DECODE_TABLE = IntArray(128) { -1 }.apply {
        ALPHABET.forEachIndexed { idx, ch -> this[ch.code] = idx }
    }

    fun encode(data: ByteArray): String {
        if (data.isEmpty()) return ""
        val out = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val hasB1 = i + 1 < data.size
            val hasB2 = i + 2 < data.size
            val b1 = if (hasB1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(ALPHABET[(triple ushr 18) and 0x3F])
            out.append(ALPHABET[(triple ushr 12) and 0x3F])
            out.append(if (hasB1) ALPHABET[(triple ushr 6) and 0x3F] else '=')
            out.append(if (hasB2) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    fun decode(encoded: String): ByteArray {
        val clean = encoded.trim()
        if (clean.isEmpty()) return ByteArray(0)
        if (clean.length % 4 != 0) throw IllegalArgumentException("Base64 inválido.")
        val padding = when {
            clean.endsWith("==") -> 2
            clean.endsWith("=") -> 1
            else -> 0
        }
        val outputLen = (clean.length / 4) * 3 - padding
        val out = ByteArray(outputLen)
        var outIndex = 0
        var i = 0
        while (i < clean.length) {
            val c0 = decodeChar(clean[i])
            val c1 = decodeChar(clean[i + 1])
            val c2 = if (clean[i + 2] == '=') 0 else decodeChar(clean[i + 2])
            val c3 = if (clean[i + 3] == '=') 0 else decodeChar(clean[i + 3])
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            if (outIndex < outputLen) out[outIndex++] = ((triple ushr 16) and 0xFF).toByte()
            if (outIndex < outputLen) out[outIndex++] = ((triple ushr 8) and 0xFF).toByte()
            if (outIndex < outputLen) out[outIndex++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out
    }

    private fun decodeChar(ch: Char): Int {
        val code = ch.code
        if (code >= DECODE_TABLE.size || DECODE_TABLE[code] < 0) {
            throw IllegalArgumentException("Caractere Base64 inválido: $ch")
        }
        return DECODE_TABLE[code]
    }
}
