package br.edu.iffar.biovision.data.local.audio

import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import br.edu.iffar.biovision.data.local.security.PassthroughLocalCrypto
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import com.google.gson.Gson
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SavedAudioRecord(
    val file: File,
    val createdAt: Long,
    val recognitions: List<BirdNetRecognition>,
    val locationName: String? = null
) {
    val id: String get() = file.nameWithoutExtension
}

/** WAV files are authoritative; adjacent .meta.enc (or legacy .json) preserves recognition results. */
class SavedAudioRepository(
    private val filesDir: File,
    private val crypto: LocalCrypto = PassthroughLocalCrypto
) {
    private val root = File(filesDir, StorageLayout.AUDIO_RECORDS_DIR)
    private val gson = Gson()
    private val encryptedStore = EncryptedFileStore(crypto)

    private data class Metadata(val createdAt: Long, val recognitions: List<BirdNetRecognition>, val locationName: String? = null)

    fun save(source: File, recognitions: List<BirdNetRecognition>, locationName: String? = null): SavedAudioRecord {
        require(source.isFile && source.length() > 44) { "Gravacao vazia ou indisponivel." }
        val now = System.currentTimeMillis()
        val folder = File(root, SimpleDateFormat("yyyy/MM", Locale.US).format(Date(now)))
        check(folder.isDirectory || folder.mkdirs()) { "Nao foi possivel criar a pasta de audio." }
        val destination = File(folder, "biovision_${now}_${UUID.randomUUID()}.wav")
        val pending = File(folder, "${destination.name}.pending")
        val recordId = destination.nameWithoutExtension
        val metadataFile = metadataTargetFile(folder, recordId)
        try {
            source.copyTo(pending)
            writeMetadata(metadataFile, recordId, Metadata(now, recognitions, locationName))
            check(pending.renameTo(destination)) { "Nao foi possivel finalizar o salvamento." }
        } catch (exception: Exception) {
            pending.delete()
            metadataFile.delete()
            throw exception
        }
        return SavedAudioRecord(destination, now, recognitions, locationName)
    }

    fun all(): List<SavedAudioRecord> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.extension.equals("wav", ignoreCase = true) && it.length() > 44 }
            .map { file ->
                val metadata = readMetadata(file.parentFile, file.nameWithoutExtension)
                SavedAudioRecord(file, metadata?.createdAt?.takeIf { it > 0 } ?: legacyDate(file), metadata?.recognitions.orEmpty(), metadata?.locationName)
            }
            .sortedByDescending { it.createdAt }
            .toList()
    }

    fun find(id: String): SavedAudioRecord? = all().firstOrNull { it.id == id }

    fun delete(id: String): Boolean {
        val record = find(id) ?: return false
        val wavDeleted = record.file.delete()
        val encFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        val jsonFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.json")
        val encDeleted = if (encFile.exists()) encFile.delete() else true
        val jsonDeleted = if (jsonFile.exists()) jsonFile.delete() else true
        return wavDeleted || encDeleted || jsonDeleted
    }

    private fun metadataTargetFile(folder: File, recordId: String): File =
        if (crypto === PassthroughLocalCrypto) {
            File(folder, "$recordId.json")
        } else {
            File(folder, "$recordId.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        }

    private fun writeMetadata(file: File, recordId: String, metadata: Metadata) {
        val json = gson.toJson(metadata)
        if (crypto === PassthroughLocalCrypto) {
            file.writeText(json)
        } else {
            encryptedStore.writeText(file, json, StorageLayout.audioMetadataAad(recordId))
        }
    }

    private fun readMetadata(folder: File?, recordId: String): Metadata? {
        if (folder == null) return null
        val encFile = File(folder, "$recordId.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        if (encFile.isFile) {
            return runCatching {
                val json = encryptedStore.readText(encFile, StorageLayout.audioMetadataAad(recordId), allowLegacyPlaintext = false)
                json?.let { gson.fromJson(it, Metadata::class.java) }
            }.getOrNull()
        }
        val legacyJson = File(folder, "$recordId.json")
        if (legacyJson.isFile) {
            return runCatching {
                gson.fromJson(legacyJson.readText(), Metadata::class.java)
            }.getOrNull()
        }
        return null
    }

    private fun legacyDate(file: File): Long = runCatching {
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply { isLenient = false }
            .parse(file.nameWithoutExtension.removePrefix("biovision_"))!!.time
    }.getOrDefault(file.lastModified())
}
