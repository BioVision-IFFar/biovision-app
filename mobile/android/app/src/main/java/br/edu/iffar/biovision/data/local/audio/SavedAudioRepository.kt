package br.edu.iffar.biovision.data.local.audio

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

/** WAV files are authoritative; adjacent JSON preserves their recognition results. */
class SavedAudioRepository(private val filesDir: File) {
    private val root = File(filesDir, "audio_records")
    private val gson = Gson()
    private data class Metadata(val createdAt: Long, val recognitions: List<BirdNetRecognition>, val locationName: String? = null)

    fun save(source: File, recognitions: List<BirdNetRecognition>, locationName: String? = null): SavedAudioRecord {
        require(source.isFile && source.length() > 44) { "Gravacao vazia ou indisponivel." }
        val now = System.currentTimeMillis()
        val folder = File(root, SimpleDateFormat("yyyy/MM", Locale.US).format(Date(now)))
        check(folder.isDirectory || folder.mkdirs()) { "Nao foi possivel criar a pasta de audio." }
        val destination = File(folder, "biovision_${now}_${UUID.randomUUID()}.wav")
        val pending = File(folder, "${destination.name}.pending")
        val metadataFile = File(folder, "${destination.nameWithoutExtension}.json")
        try {
            source.copyTo(pending)
            metadataFile.writeText(gson.toJson(Metadata(now, recognitions, locationName)))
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
                val metadata = runCatching {
                    gson.fromJson(File(file.parentFile, "${file.nameWithoutExtension}.json").readText(), Metadata::class.java)
                }.getOrNull()
                SavedAudioRecord(file, metadata?.createdAt?.takeIf { it > 0 } ?: legacyDate(file), metadata?.recognitions.orEmpty(), metadata?.locationName)
            }
            .sortedByDescending { it.createdAt }
            .toList()
    }

    fun find(id: String): SavedAudioRecord? = all().firstOrNull { it.id == id }

    fun delete(id: String): Boolean {
        val record = find(id) ?: return false
        val wavDeleted = record.file.delete()
        val jsonFile = File(record.file.parentFile, "${record.file.nameWithoutExtension}.json")
        val jsonDeleted = if (jsonFile.exists()) jsonFile.delete() else true
        return wavDeleted || jsonDeleted
    }

    private fun legacyDate(file: File): Long = runCatching {
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply { isLenient = false }
            .parse(file.nameWithoutExtension.removePrefix("biovision_"))!!.time
    }.getOrDefault(file.lastModified())
}
