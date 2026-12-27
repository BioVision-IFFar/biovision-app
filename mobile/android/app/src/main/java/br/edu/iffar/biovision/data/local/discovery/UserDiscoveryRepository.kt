package br.edu.iffar.biovision.data.local.discovery

import android.content.Context
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

class UserDiscoveryRepository(private val context: Context) {
    private val gson = Gson()
    private var activeFile: File? = null
    private val _discoveries = MutableStateFlow<List<UserSpeciesDiscovery>>(emptyList())
    val discoveries: StateFlow<List<UserSpeciesDiscovery>>
        get() {
            ensureLoaded()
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
        ensureLoaded()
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
        val target = activeFile ?: BioVisionStorage.layout(context).discoveriesFile.also { activeFile = it }
        EncryptedFileStore(BioVisionStorage.crypto(context))
            .writeText(target, gson.toJson(value), StorageLayout.AAD_DISCOVERIES)
    }

    @Synchronized
    fun reload() {
        activeFile = BioVisionStorage.layout(context).discoveriesFile
        _discoveries.value = load()
    }

    @Synchronized
    private fun ensureLoaded() {
        val target = BioVisionStorage.layout(context).discoveriesFile
        if (target == activeFile) return
        activeFile = target
        _discoveries.value = load()
    }

    private fun load(): List<UserSpeciesDiscovery> = runCatching {
        val file = activeFile ?: return emptyList()
        val text = EncryptedFileStore(BioVisionStorage.crypto(context))
            .readText(file, StorageLayout.AAD_DISCOVERIES, allowLegacyPlaintext = true)
            ?: return emptyList()
        gson.fromJson<List<UserSpeciesDiscovery>>(
            text,
            object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        ).orEmpty()
    }.getOrDefault(emptyList())

    private fun String.normalized(): String = trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

    @Synchronized
    fun clearLocalState() {
        activeFile = null
        _discoveries.value = emptyList()
    }
}
