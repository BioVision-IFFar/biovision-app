package br.edu.iffar.biovision.data.local.storage

import android.content.Context
import android.util.Base64
import br.edu.iffar.biovision.data.local.SessionManager
import br.edu.iffar.biovision.data.local.security.AndroidKeyStoreCrypto
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Central Android storage manager for BioVision.
 * Guarantees idempotent migration into biovision/{files,models,catalogo} before any repository reads/writes.
 */
object BioVisionStorage {
    @Volatile
    private var initializedFilesDir: File? = null

    @Volatile
    private var cachedLayout: StorageLayout? = null

    @Volatile
    private var cachedCrypto: LocalCrypto? = null

    @Volatile
    private var cachedSettingsStore: SettingsStore? = null

    fun ensureInitialized(context: Context): StorageLayout {
        val appContext = context.applicationContext
        val appFilesDir = appContext.filesDir
        val existing = cachedLayout
        if (existing != null && initializedFilesDir == appFilesDir && existing.rootDir.isDirectory) {
            return existing
        }
        return synchronized(this) {
            val current = cachedLayout
            if (current != null && initializedFilesDir == appFilesDir && current.rootDir.isDirectory) {
                return@synchronized current
            }
            val layout = StorageLayout(appFilesDir)
            val crypto = cachedCrypto ?: AndroidKeyStoreCrypto().also { cachedCrypto = it }
            StorageMigrator(
                layout = layout,
                crypto = crypto,
                legacyPreferences = AndroidLegacyPreferencesBridge(appContext)
            ).migrateIfNeeded()
            layout.ensureDirectories()
            initializedFilesDir = appFilesDir
            cachedLayout = layout
            cachedSettingsStore = SettingsStore(layout.userSettingsFile, crypto)
            layout
        }
    }

    fun layout(context: Context): StorageLayout = ensureInitialized(context)

    fun filesDir(context: Context): File = ensureInitialized(context).filesDir

    fun modelsDir(context: Context): File = ensureInitialized(context).modelsDir

    fun catalogoDir(context: Context): File = ensureInitialized(context).catalogoDir

    fun crypto(context: Context): LocalCrypto {
        ensureInitialized(context)
        return cachedCrypto ?: synchronized(this) {
            cachedCrypto ?: AndroidKeyStoreCrypto().also { cachedCrypto = it }
        }
    }

    fun settingsStore(context: Context): SettingsStore {
        ensureInitialized(context)
        return cachedSettingsStore ?: synchronized(this) {
            cachedSettingsStore ?: SettingsStore(layout(context).userSettingsFile, crypto(context))
                .also { cachedSettingsStore = it }
        }
    }

    fun invalidateInitialization() {
        synchronized(this) {
            initializedFilesDir = null
            cachedLayout = null
            cachedSettingsStore = null
        }
    }
}

private class AndroidLegacyPreferencesBridge(
    private val context: Context
) : LegacyPreferencesBridge {
    private val localPrefs get() = context.getSharedPreferences(LOCAL_USER_PREFS, Context.MODE_PRIVATE)
    private val notificationPrefs get() = context.getSharedPreferences(NOTIFICATION_PERMISSION_PREFS, Context.MODE_PRIVATE)

    override fun read(): LegacyPreferencesData {
        val prefs = localPrefs
        val existingStorageKey = prefs.getString("storage_key", null)
        val derivedKey = existingStorageKey ?: deriveLegacySessionStorageKey()
        val hasLocalData = prefs.all.isNotEmpty()
        val askedNotif = notificationPrefs.getBoolean("asked", false)
        if (!hasLocalData && !askedNotif && derivedKey == null) {
            return LegacyPreferencesData()
        }
        return LegacyPreferencesData(
            name = prefs.getString("name", null)?.takeIf { it.isNotBlank() },
            storageKey = derivedKey,
            language = prefs.getString("language", null)?.takeIf { it.isNotBlank() },
            termsAccepted = prefs.getBoolean("terms_accepted", false),
            termsRevision = prefs.getString("terms_revision", null)?.takeIf { it.isNotBlank() },
            termsAcceptedAtMillis = prefs.getLong("terms_accepted_at", 0L).takeIf { it > 0L },
            airTutorialSeen = prefs.getBoolean("air_tutorial_seen", false),
            notificationPermissionAsked = askedNotif
        )
    }

    override fun clearAll() {
        localPrefs.edit().clear().commit()
        notificationPrefs.edit().clear().commit()
        SessionManager(context).clearSession()
    }

    private fun deriveLegacySessionStorageKey(): String? {
        val session = SessionManager(context)
        val tokenSubject = session.getAuthToken()
            ?.split('.')
            ?.getOrNull(1)
            ?.let(::decodeTokenSubject)
        val identity = tokenSubject
            ?: session.getUserId()
            ?: session.getUserEmail()
            ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(identity.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(24)
    }

    private fun decodeTokenSubject(payload: String): String? = runCatching {
        val decoded = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        JSONObject(decoded.toString(Charsets.UTF_8)).opt("sub")?.toString()?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private companion object {
        const val LOCAL_USER_PREFS = "biovision_local_user"
        const val NOTIFICATION_PERMISSION_PREFS = "notification_permission"
    }
}
