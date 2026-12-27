package br.edu.iffar.biovision.data.local.photo

import br.edu.iffar.biovision.data.local.air.AirCount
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

data class PhotoRecognition(
    val scientificName: String,
    val commonName: String,
    val confidence: Int,
    val imageUrl: String? = null
)

data class SavedPhotoRecord(
    val file: File,
    val createdAt: Long,
    val recognitions: List<PhotoRecognition>,
    val locationName: String? = null,
    val airCount: AirCount? = null
) {
    val id: String get() = file.nameWithoutExtension
}

/**
 * Gerencia os registros de fotos salvos em disco (JPG/PNG + metadados protegidos .meta.enc).
 */
class SavedPhotoRepository(
    private val filesDir: File,
    private val crypto: LocalCrypto = PassthroughLocalCrypto
) {
    private val root = File(filesDir, StorageLayout.PHOTO_RECORDS_DIR)
    private val gson = Gson()
    private val encryptedStore = EncryptedFileStore(crypto)

    private data class Metadata(
        val createdAt: Long,
        val recognitions: List<PhotoRecognition>,
        val locationName: String? = null,
        val airCount: AirCount? = null
    )

    fun save(source: File, recognitions: List<PhotoRecognition>, locationName: String? = null, airCount: AirCount? = null): SavedPhotoRecord {
        require(source.isFile && source.length() > 0) { "Foto indisponível." }
        val now = System.currentTimeMillis()
        val folder = File(root, SimpleDateFormat("yyyy/MM", Locale.US).format(Date(now)))
        check(folder.isDirectory || folder.mkdirs()) { "Não foi possível criar a pasta de fotos." }
        val destination = File(folder, "biovision_photo_${now}_${UUID.randomUUID()}.jpg")
        val recordId = destination.nameWithoutExtension
        val metadataFile = metadataTargetFile(folder, recordId)
        try {
            source.copyTo(destination, overwrite = true)
            writeMetadata(metadataFile, recordId, Metadata(now, recognitions, locationName, airCount))
        } catch (exception: Exception) {
            destination.delete()
            metadataFile.delete()
            throw exception
        }
        return SavedPhotoRecord(destination, now, recognitions, locationName, airCount)
    }

    fun all(): List<SavedPhotoRecord> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && (it.extension.equals("jpg", ignoreCase = true) || it.extension.equals("png", ignoreCase = true)) && it.length() > 0 }
            .map { file ->
                val metadata = readMetadata(file.parentFile, file.nameWithoutExtension)
                SavedPhotoRecord(file, metadata?.createdAt ?: file.lastModified(), metadata?.recognitions.orEmpty(), metadata?.locationName, metadata?.airCount)
            }
            .sortedByDescending { it.createdAt }
            .toList()
    }

    fun find(id: String): SavedPhotoRecord? = all().firstOrNull { it.id == id }

    fun delete(id: String): Boolean {
        val record = find(id) ?: return false
        val photoDeleted = record.file.delete()
        val encFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        val jsonFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.json")
        val encDeleted = if (encFile.exists()) encFile.delete() else true
        val jsonDeleted = if (jsonFile.exists()) jsonFile.delete() else true
        return photoDeleted || encDeleted || jsonDeleted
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
            encryptedStore.writeText(file, json, StorageLayout.photoMetadataAad(recordId))
        }
    }

    private fun readMetadata(folder: File?, recordId: String): Metadata? {
        if (folder == null) return null
        val encFile = File(folder, "$recordId.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        if (encFile.isFile) {
            return runCatching {
                val json = encryptedStore.readText(encFile, StorageLayout.photoMetadataAad(recordId), allowLegacyPlaintext = false)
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
}
