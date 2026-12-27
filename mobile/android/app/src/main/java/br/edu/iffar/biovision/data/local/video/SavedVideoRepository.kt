package br.edu.iffar.biovision.data.local.video

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import br.edu.iffar.biovision.data.local.air.AirCount
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import br.edu.iffar.biovision.data.local.security.PassthroughLocalCrypto
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import com.google.gson.Gson
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class SavedVideoRecord(
    val file: File,
    val thumbnailFile: File?,
    val createdAt: Long,
    val recognitions: List<PhotoRecognition>,
    val locationName: String? = null,
    val airCount: AirCount? = null
) {
    val id: String get() = file.nameWithoutExtension
}

/**
 * Gerencia os registros de vídeos salvos em disco (MP4 + JPG miniatura + metadados protegidos .meta.enc).
 */
class SavedVideoRepository(
    private val filesDir: File,
    private val crypto: LocalCrypto = PassthroughLocalCrypto
) {
    private val root = File(filesDir, StorageLayout.VIDEO_RECORDS_DIR)
    private val gson = Gson()
    private val encryptedStore = EncryptedFileStore(crypto)

    private data class Metadata(
        val createdAt: Long,
        val recognitions: List<PhotoRecognition>,
        val locationName: String? = null,
        val airCount: AirCount? = null
    )

    fun save(source: File, recognitions: List<PhotoRecognition>, locationName: String? = null, airCount: AirCount? = null): SavedVideoRecord {
        require(source.isFile && source.length() > 0) { "Vídeo indisponível." }
        val now = System.currentTimeMillis()
        val folder = File(root, SimpleDateFormat("yyyy/MM", Locale.US).format(Date(now)))
        check(folder.isDirectory || folder.mkdirs()) { "Não foi possível criar a pasta de vídeos." }

        val uniqueId = UUID.randomUUID()
        val destination = File(folder, "biovision_video_${now}_${uniqueId}.mp4")
        val thumbnailFile = File(folder, "biovision_video_${now}_${uniqueId}_thumb.jpg")
        val recordId = destination.nameWithoutExtension
        val metadataFile = metadataTargetFile(folder, recordId)

        try {
            source.copyTo(destination, overwrite = true)
            generateThumbnail(destination, thumbnailFile)
            writeMetadata(metadataFile, recordId, Metadata(now, recognitions, locationName, airCount))
        } catch (exception: Exception) {
            destination.delete()
            thumbnailFile.delete()
            metadataFile.delete()
            throw exception
        }
        return SavedVideoRecord(destination, thumbnailFile.takeIf { it.exists() }, now, recognitions, locationName, airCount)
    }

    fun all(): List<SavedVideoRecord> {
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown()
            .filter { it.isFile && it.extension.equals("mp4", ignoreCase = true) && it.length() > 0 }
            .map { file ->
                val metadata = readMetadata(file.parentFile, file.nameWithoutExtension)
                val thumb = File(file.parentFile, "${file.nameWithoutExtension}_thumb.jpg").takeIf { it.isFile && it.length() > 0 }
                SavedVideoRecord(file, thumb, metadata?.createdAt ?: file.lastModified(), metadata?.recognitions.orEmpty(), metadata?.locationName, metadata?.airCount)
            }
            .sortedByDescending { it.createdAt }
            .toList()
    }

    fun find(id: String): SavedVideoRecord? = all().firstOrNull { it.id == id }

    fun delete(id: String): Boolean {
        val record = find(id) ?: return false
        val videoDeleted = record.file.delete()
        val thumbFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}_thumb.jpg")
        if (thumbFile.exists()) thumbFile.delete()
        val encFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        val jsonFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.json")
        val encDeleted = if (encFile.exists()) encFile.delete() else true
        val jsonDeleted = if (jsonFile.exists()) jsonFile.delete() else true
        return videoDeleted || encDeleted || jsonDeleted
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
            encryptedStore.writeText(file, json, StorageLayout.videoMetadataAad(recordId))
        }
    }

    private fun readMetadata(folder: File?, recordId: String): Metadata? {
        if (folder == null) return null
        val encFile = File(folder, "$recordId.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        if (encFile.isFile) {
            return runCatching {
                val json = encryptedStore.readText(encFile, StorageLayout.videoMetadataAad(recordId), allowLegacyPlaintext = false)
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

    private fun generateThumbnail(videoFile: File, outputFile: File) {
        var retriever: MediaMetadataRetriever? = null
        try {
            retriever = MediaMetadataRetriever()
            retriever.setDataSource(videoFile.absolutePath)
            val bitmap = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (bitmap != null) {
                FileOutputStream(outputFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                bitmap.recycle()
            }
        } catch (_: Throwable) {
            // Se falhar na geração de thumbnail (ou em ambiente JVM), o vídeo continua salvo
        } finally {
            try {
                retriever?.release()
            } catch (_: Throwable) {}
        }
    }
}
