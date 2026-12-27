package br.edu.iffar.biovision.data.local.notifications

import android.content.Context
import android.util.AtomicFile
import br.edu.iffar.biovision.data.local.AccountStorage
import br.edu.iffar.biovision.ui.recognition.RecognizedSpeciesItem
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID
import br.edu.iffar.biovision.data.local.air.AirCount
import br.edu.iffar.biovision.data.local.air.AirAnalysis

data class StoredAirResult(val summary: AirCount, val photoPath: String, val cropPath: String?, val videoPath: String?) {
    fun analysis(): AirAnalysis {
        val photo = File(photoPath)
        val video = videoPath?.let(::File)
        require(photo.isFile && (video == null || video.isFile)) { "Arquivo da contagem indisponível." }
        return AirAnalysis(summary, photo, cropPath?.let(::File)?.takeIf { it.isFile }, video)
    }
}

data class LocalNotification(
    val id: String = UUID.randomUUID().toString(),
    val kind: String,
    val title: String,
    val message: String,
    val createdAt: Long = System.currentTimeMillis(),
    val status: String = "ready",
    val progress: Int = -1,
    val modelId: String? = null,
    val scientificName: String? = null,
    val mediaPath: String? = null,
    val locationName: String? = null,
    val species: List<RecognizedSpeciesItem> = emptyList(),
    val saved: Boolean = false,
    val parentId: String? = null,
    val airCategory: String? = null,
    val airIsVideo: Boolean = false,
    val airResult: StoredAirResult? = null
) {
    val active: Boolean get() = status == "queued" || status == "running"
}

class NotificationHistory(private val context: Context, private val storage: File? = null) {
    private val gson = Gson()
    private fun directory() = storage ?: AccountStorage.filesDir(context)
    private fun file() = AtomicFile(File(directory(), "notifications.json"))
    private val mutable = MutableStateFlow(load())
    val entries = mutable.asStateFlow()

    private fun load(): List<LocalNotification> = runCatching {
        file().openRead().bufferedReader().use {
            gson.fromJson<List<LocalNotification>>(it, object : TypeToken<List<LocalNotification>>() {}.type).orEmpty()
        }
    }.getOrDefault(emptyList())

    @Synchronized fun get(id: String) = mutable.value.find { it.id == id }

    @Synchronized fun add(entry: LocalNotification) {
        if (entry.parentId != null && get(entry.parentId) == null) return
        write(listOf(entry) + mutable.value.filterNot { it.id == entry.id })
    }

    // Older records can be linked only when the original observation timestamp matches exactly.
    @Synchronized fun groupLegacyDiscoveries(discoveries: List<br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery>) {
        val parents = mutable.value.filter { it.kind == "video" && it.status == "ready" }
        val updated = mutable.value.map { item ->
            if (item.kind != "discovery" || item.parentId != null) return@map item
            val discovery = discoveries.find { it.scientificName.equals(item.scientificName, ignoreCase = true) }
                ?: return@map item
            val parent = parents.singleOrNull { parent ->
                parent.createdAt == discovery.firstObservedAtMillis &&
                    discovery.sources.any { it.sourceType == "video" && it.firstObservedAtMillis == parent.createdAt } &&
                    parent.species.any { it.scientificName.equals(item.scientificName, ignoreCase = true) }
            }
            if (parent == null) item else item.copy(parentId = parent.id)
        }
        if (updated != mutable.value) {
            write(updated)
            updated.filter { it.parentId != null }.forEach { DeviceNotifications.cancel(context, it.id) }
        }
    }

    // Deleted jobs cannot recreate their history entry after cancellation.
    @Synchronized fun update(id: String, transform: (LocalNotification) -> LocalNotification): LocalNotification? {
        val previous = get(id) ?: return null
        val next = transform(previous)
        write(mutable.value.map { if (it.id == id) next else it })
        return next
    }

    @Synchronized fun remove(id: String) {
        val removed = mutable.value.filter { it.id == id || it.parentId == id }
        write(mutable.value.filterNot { it.id == id || it.parentId == id })
        removed.forEach { DeviceNotifications.cancel(context, it.id) }
    }

    @Synchronized fun notifyDevice(id: String) {
        get(id)?.takeIf { it.parentId == null }?.let { DeviceNotifications.show(context, it) }
    }

    @Synchronized fun clear() { write(emptyList()) }

    fun jobDirectory(id: String): File {
        require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false))
        return File(directory(), "notification_jobs/$id")
    }

    private fun write(entries: List<LocalNotification>) {
        val atomic = file()
        val output = atomic.startWrite()
        try {
            output.write(gson.toJson(entries).toByteArray(Charsets.UTF_8))
            atomic.finishWrite(output)
            mutable.value = entries
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
    }
}
