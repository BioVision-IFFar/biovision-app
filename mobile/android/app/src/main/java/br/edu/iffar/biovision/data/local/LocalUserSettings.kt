package br.edu.iffar.biovision.data.local

import android.content.Context
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.data.local.storage.LocalSettingsData

/**
 * Local user settings persisted encrypted at rest in biovision/catalogo/user_settings.enc.
 */
class LocalUserSettings(private val context: Context) {
    private val store get() = BioVisionStorage.settingsStore(context)

    fun snapshot(): LocalSettingsData = store.load()

    fun restore(data: LocalSettingsData) {
        store.save(data)
    }

    fun name(): String? = store.load().name?.takeIf { it.isNotBlank() }

    fun saveName(value: String) {
        val name = value.trim().replace(Regex("\\s+"), " ")
        require(name.isNotEmpty() && name.length <= 50)
        store.update { it.copy(name = name) }
    }

    fun storageKey(): String? = store.load().storageKey?.takeIf { it.isNotBlank() }

    fun saveStorageKey(value: String) {
        store.update { it.copy(storageKey = value) }
    }

    fun language(): String = store.load().language.ifBlank { "pt" }

    fun saveLanguage(value: String) {
        store.update { it.copy(language = value.trim().lowercase().ifBlank { "pt" }) }
    }

    fun hasAcceptedTerms(): Boolean = runCatching {
        val current = store.load()
        current.termsRevision == TermsDocuments.load(context, current.language.ifBlank { "pt" }).revision
    }.getOrDefault(false)

    fun acceptTerms(revision: String) {
        store.update {
            it.copy(
                termsAccepted = true,
                termsRevision = revision,
                termsAcceptedAtMillis = System.currentTimeMillis()
            )
        }
    }

    fun saveTermsAccepted(accepted: Boolean) {
        if (accepted) {
            acceptTerms(TermsDocuments.load(context, language()).revision)
        } else {
            store.update {
                it.copy(
                    termsAccepted = false,
                    termsRevision = null,
                    termsAcceptedAtMillis = null
                )
            }
        }
    }

    fun hasSeenAirTutorial(): Boolean = store.load().airTutorialSeen

    fun markAirTutorialSeen() {
        store.update { it.copy(airTutorialSeen = true) }
    }

    fun setAirTutorialSeen(seen: Boolean) {
        store.update { it.copy(airTutorialSeen = seen) }
    }

    fun hasAskedNotificationPermission(): Boolean = store.load().notificationPermissionAsked

    fun markNotificationPermissionAsked() {
        store.update { it.copy(notificationPermissionAsked = true) }
    }

    fun clear() {
        store.clear()
    }
}
