package br.edu.iffar.biovision.data.local

import android.content.Context
import android.util.Base64
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Compatibility facade forwarding to centralized BioVisionStorage (`biovision/{files,models,catalogo}`).
 */
object AccountStorage {
    fun filesDir(context: Context): File = BioVisionStorage.filesDir(context)

    fun catalogoDir(context: Context): File = BioVisionStorage.catalogoDir(context)

    @Synchronized
    fun accountKey(context: Context): String {
        BioVisionStorage.ensureInitialized(context)
        val localSettings = LocalUserSettings(context)
        localSettings.storageKey()?.let { return it }
        val session = SessionManager(context.applicationContext)
        val tokenSubject = session.getAuthToken()
            ?.split('.')
            ?.getOrNull(1)
            ?.let(::decodeTokenSubject)
        val identity = tokenSubject
            ?: session.getUserId()
            ?: session.getUserEmail()
            ?: "anonymous"
        val key = MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
        localSettings.saveStorageKey(key)
        return key
    }

    private fun decodeTokenSubject(payload: String): String? = runCatching {
        val decoded = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        JSONObject(decoded.toString(Charsets.UTF_8)).opt("sub")?.toString()?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
