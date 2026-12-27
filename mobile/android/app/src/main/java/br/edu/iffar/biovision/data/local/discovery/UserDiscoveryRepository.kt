package br.edu.iffar.biovision.data.local.discovery

import android.content.Context
import br.edu.iffar.biovision.data.local.AccountStorage
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

class UserDiscoveryRepository(private val context: Context) {
    private val gson = Gson()
    private var activeDirectory: File? = null
    private var activeFile: File? = null
    private val _discoveries = MutableStateFlow<List<UserSpeciesDiscovery>>(emptyList())
    val discoveries: StateFlow<List<UserSpeciesDiscovery>>
        get() {
            ensureCurrentAccount()
            return _discoveries.asStateFlow()
        }

    /** Returns true only when a species or its recognition source is new. */
    @Synchronized fun markDiscovered(
        scientificName: String,
        commonName: String,
        sourceType: String,
        modelName: String,
        occurredAtMillis: Long,
        locationName: String?,
        parentNotificationId: String? = null
    ): Boolean {
        ensureCurrentAccount()
        val normalized = scientificName.normalized()
        val current = _discoveries.value.toMutableList()
        val index = current.indexOfFirst { it.scientificName.normalized() == normalized }
        val source = DiscoverySource(sourceType, modelName, occurredAtMillis, locationName)

        if (index < 0) {
            current += UserSpeciesDiscovery(scientificName, commonName, occurredAtMillis, locationName, listOf(source))
            replace(current)
            val entry = br.edu.iffar.biovision.data.local.notifications.LocalNotification(
                kind = "discovery", title = "Nova especie encontrada",
                message = commonName.ifBlank { scientificName }, scientificName = scientificName,
                parentId = parentNotificationId)
            (context.applicationContext as br.edu.iffar.biovision.BioVisionApplication).notificationHistory.add(entry)
            (context.applicationContext as br.edu.iffar.biovision.BioVisionApplication).notificationHistory.notifyDevice(entry.id)
            return true
        }

        val existing = current[index]
        val updated = existing.withRecognitionSource(source)
        if (updated == existing) return false
        val newSource = existing.sources.none { it.sourceType == sourceType }
        current[index] = updated
        replace(current)
        return newSource
    }

    private fun replace(value: List<UserSpeciesDiscovery>) {
        _discoveries.value = value
        activeFile?.writeText(gson.toJson(value))
    }

    private fun ensureCurrentAccount() {
        val directory = AccountStorage.filesDir(context)
        if (directory == activeDirectory) return
        activeDirectory = directory
        activeFile = File(directory, "user_species_discoveries.json")
        _discoveries.value = load()
    }

    private fun load(): List<UserSpeciesDiscovery> = runCatching {
        val file = activeFile ?: return emptyList()
        if (!file.isFile) emptyList()
        else gson.fromJson<List<UserSpeciesDiscovery>>(
            file.readText(),
            object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        ).orEmpty()
    }.getOrDefault(emptyList())

    private fun String.normalized(): String = trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    fun clearLocalState() {
        activeDirectory = null
        activeFile = null
        _discoveries.value = emptyList()
    }
}
