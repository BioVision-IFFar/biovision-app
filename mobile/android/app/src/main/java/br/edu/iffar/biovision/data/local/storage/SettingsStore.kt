package br.edu.iffar.biovision.data.local.storage

import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import com.google.gson.Gson
import java.io.File

data class LocalSettingsData(
    val name: String? = null,
    val storageKey: String? = null,
    val language: String = "pt",
    val termsAccepted: Boolean = false,
    val termsRevision: String? = null,
    val termsAcceptedAtMillis: Long? = null,
    val airTutorialSeen: Boolean = false,
    val notificationPermissionAsked: Boolean = false
)

/**
 * Encrypted, atomic settings repository stored in biovision/catalogo/user_settings.enc.
 * Pure Kotlin/JVM implementation testable without Android runtime.
 */
class SettingsStore(
    private val file: File,
    crypto: LocalCrypto
) {
    private val store = EncryptedFileStore(crypto)
    private val gson = Gson()

    @Synchronized
    fun load(): LocalSettingsData {
        if (!file.isFile) return LocalSettingsData()
        return runCatching {
            val json = store.readText(file, StorageLayout.AAD_USER_SETTINGS, allowLegacyPlaintext = false)
                ?: return LocalSettingsData()
            gson.fromJson(json, LocalSettingsData::class.java) ?: LocalSettingsData()
        }.getOrDefault(LocalSettingsData())
    }

    @Synchronized
    fun save(data: LocalSettingsData) {
        val sanitized = data.copy(
            name = data.name?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() },
            language = data.language.trim().lowercase().ifBlank { "pt" }
        )
        store.writeText(file, gson.toJson(sanitized), StorageLayout.AAD_USER_SETTINGS)
    }

    @Synchronized
    fun update(transform: (LocalSettingsData) -> LocalSettingsData): LocalSettingsData {
        val next = transform(load())
        save(next)
        return next
    }

    @Synchronized
    fun clear() {
        if (file.exists()) {
            file.delete()
        }
    }
}
