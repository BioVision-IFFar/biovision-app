package br.edu.iffar.biovision.data.local.video

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import com.google.gson.Gson
import br.edu.iffar.biovision.data.local.air.AirCount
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
 * Gerencia os registros de vídeos salvos em disco (MP4 + JPG miniatura + JSON de metadados).
 */
class SavedVideoRepository(private val filesDir: File) {
    private val root = File(filesDir, "video_records")
    private val gson = Gson()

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
        val metadataFile = File(folder, "${destination.nameWithoutExtension}.json")

        try {
            source.copyTo(destination, overwrite = true)
            generateThumbnail(destination, thumbnailFile)
            metadataFile.writeText(gson.toJson(Metadata(now, recognitions, locationName, airCount)))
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
                val metadata = runCatching {
                    gson.fromJson(File(file.parentFile, "${file.nameWithoutExtension}.json").readText(), Metadata::class.java)
                }.getOrNull()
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
        val jsonFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.json")
        val jsonDeleted = if (jsonFile.exists()) jsonFile.delete() else true
        return videoDeleted || jsonDeleted
    }

    private fun generateThumbnail(videoFile: File, outputFile: File) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val bitmap = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
            if (bitmap != null) {
                FileOutputStream(outputFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                }
                bitmap.recycle()
            }
        } catch (_: Exception) {
            // Se falhar na geração de thumbnail, o vídeo continua salvo
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }
}
