package br.edu.iffar.biovision.data.local.photo

import com.google.gson.Gson
import br.edu.iffar.biovision.data.local.air.AirCount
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
 * Gerencia os registros de fotos salvos em disco (WAV/JPG + JSON de metadados).
 */
class SavedPhotoRepository(private val filesDir: File) {
    private val root = File(filesDir, "photo_records")
    private val gson = Gson()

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
        val metadataFile = File(folder, "${destination.nameWithoutExtension}.json")
        try {
            source.copyTo(destination, overwrite = true)
            metadataFile.writeText(gson.toJson(Metadata(now, recognitions, locationName, airCount)))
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
                val metadata = runCatching {
                    gson.fromJson(File(file.parentFile, "${file.nameWithoutExtension}.json").readText(), Metadata::class.java)
                }.getOrNull()
                SavedPhotoRecord(file, metadata?.createdAt ?: file.lastModified(), metadata?.recognitions.orEmpty(), metadata?.locationName, metadata?.airCount)
            }
            .sortedByDescending { it.createdAt }
            .toList()
    }

    fun find(id: String): SavedPhotoRecord? = all().firstOrNull { it.id == id }

    fun delete(id: String): Boolean {
        val record = find(id) ?: return false
        val photoDeleted = record.file.delete()
        val jsonFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.json")
        val jsonDeleted = if (jsonFile.exists()) jsonFile.delete() else true
        return photoDeleted || jsonDeleted
    }
}
