package br.edu.iffar.biovision.data.local

import android.content.Context

class LocalUserSettings(private val context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("biovision_local_user", Context.MODE_PRIVATE)

    fun name(): String? = prefs.getString("name", null)?.takeIf { it.isNotBlank() }

    fun saveName(value: String) {
        val name = value.trim().replace(Regex("\\s+"), " ")
        require(name.isNotEmpty() && name.length <= 50)
        prefs.edit().putString("name", name).apply()
    }

    fun storageKey(): String? = prefs.getString("storage_key", null)

    fun saveStorageKey(value: String) {
        prefs.edit().putString("storage_key", value).commit()
    }

    fun language(): String = prefs.getString("language", "pt") ?: "pt"

    fun saveLanguage(value: String) {
        prefs.edit().putString("language", value.trim().lowercase()).apply()
    }

    fun hasAcceptedTerms(): Boolean = runCatching {
        prefs.getString("terms_revision", null) == TermsDocuments.load(context, language()).revision
    }.getOrDefault(false)

    fun acceptTerms(revision: String) {
        prefs.edit().putBoolean("terms_accepted", true)
            .putString("terms_revision", revision).putLong("terms_accepted_at", System.currentTimeMillis()).apply()
    }

    fun saveTermsAccepted(accepted: Boolean) {
        if (accepted) acceptTerms(TermsDocuments.load(context, language()).revision)
        else prefs.edit().putBoolean("terms_accepted", false).remove("terms_revision").apply()
    }

    fun hasSeenAirTutorial(): Boolean = prefs.getBoolean("air_tutorial_seen", false)

    fun markAirTutorialSeen() {
        prefs.edit().putBoolean("air_tutorial_seen", true).apply()
    }

    fun clear() {
        prefs.edit().clear().commit()
    }
}
