package br.edu.iffar.biovision.data.local.storage

import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.discovery.DiscoverySource
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.discovery.recordedLocations
import br.edu.iffar.biovision.data.local.notifications.LocalNotification
import br.edu.iffar.biovision.data.local.notifications.StoredAirResult
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.util.Locale

data class LegacyPreferencesData(
    val name: String? = null,
    val storageKey: String? = null,
    val language: String? = null,
    val termsAccepted: Boolean = false,
    val termsRevision: String? = null,
    val termsAcceptedAtMillis: Long? = null,
    val airTutorialSeen: Boolean = false,
    val notificationPermissionAsked: Boolean = false
) {
    fun hasAnyData(): Boolean =
        !name.isNullOrBlank() ||
            !storageKey.isNullOrBlank() ||
            !language.isNullOrBlank() ||
            termsAccepted ||
            !termsRevision.isNullOrBlank() ||
            airTutorialSeen ||
            notificationPermissionAsked
}

interface LegacyPreferencesBridge {
    fun read(): LegacyPreferencesData
    fun clearAll()
}

data class StorageState(
    val version: Int = 0,
    val completedPhases: Set<String> = emptySet(),
    val migratedAtMillis: Long? = null
)

/**
 * Safe, idempotent, crash-resilient migrator from legacy scattered storage
 * (files/accounts/<hash>/, files/models/, legacy media record folders, plaintext SharedPreferences)
 * into the unified biovision/{files,models,catalogo} layout with AES-256-GCM encryption at rest.
 */
class StorageMigrator(
    private val layout: StorageLayout,
    private val crypto: LocalCrypto,
    private val legacyPreferences: LegacyPreferencesBridge
) {
    private val gson = Gson()
    private val encryptedStore = EncryptedFileStore(crypto)
    private val settingsStore = SettingsStore(layout.userSettingsFile, crypto)

    @Synchronized
    fun migrateIfNeeded(): StorageState {
        layout.ensureDirectories()
        var state = readState()
        if (state.version >= CURRENT_STORAGE_VERSION && !hasPendingLegacyArtifacts()) {
            return state
        }

        if (PHASE_PREPARE_DIRS !in state.completedPhases) {
            layout.ensureDirectories()
            state = recordPhase(state, PHASE_PREPARE_DIRS)
        }

        if (PHASE_MIGRATE_MODELS !in state.completedPhases) {
            migrateModels()
            state = recordPhase(state, PHASE_MIGRATE_MODELS)
        }

        if (PHASE_MIGRATE_MEDIA !in state.completedPhases) {
            migrateMedia()
            state = recordPhase(state, PHASE_MIGRATE_MEDIA)
        }

        if (PHASE_MIGRATE_CATALOG !in state.completedPhases) {
            migrateCatalog()
            state = recordPhase(state, PHASE_MIGRATE_CATALOG)
        }

        if (PHASE_MIGRATE_SETTINGS !in state.completedPhases) {
            migrateSettings()
            state = recordPhase(state, PHASE_MIGRATE_SETTINGS)
        }

        if (PHASE_CLEANUP_LEGACY !in state.completedPhases) {
            cleanupLegacy()
            state = StorageState(
                version = CURRENT_STORAGE_VERSION,
                completedPhases = ALL_PHASES,
                migratedAtMillis = System.currentTimeMillis()
            )
            writeState(state)
        } else if (state.version < CURRENT_STORAGE_VERSION) {
            state = state.copy(
                version = CURRENT_STORAGE_VERSION,
                migratedAtMillis = state.migratedAtMillis ?: System.currentTimeMillis()
            )
            writeState(state)
        }
        return state
    }

    private fun legacyDataRoots(): List<File> {
        val roots = mutableListOf<File>()
        val accountsRoot = File(layout.appFilesDir, "accounts")
        if (accountsRoot.isDirectory) {
            accountsRoot.listFiles()
                ?.filter { it.isDirectory }
                ?.sortedBy { it.name }
                ?.let(roots::addAll)
        }
        roots += layout.appFilesDir
        return roots
    }

    private fun hasPendingLegacyArtifacts(): Boolean {
        val legacyCandidates = listOf(
            File(layout.appFilesDir, "accounts"),
            File(layout.appFilesDir, "models"),
            File(layout.appFilesDir, StorageLayout.PHOTO_RECORDS_DIR),
            File(layout.appFilesDir, StorageLayout.VIDEO_RECORDS_DIR),
            File(layout.appFilesDir, StorageLayout.AUDIO_RECORDS_DIR),
            File(layout.appFilesDir, "user_species_discoveries.json"),
            File(layout.appFilesDir, "recognition_history.json"),
            File(layout.appFilesDir, "notifications.json"),
            File(layout.appFilesDir, "notification_jobs"),
            File(layout.appFilesDir, "today_species.json")
        )
        return legacyCandidates.any { it.exists() } || legacyPreferences.read().hasAnyData()
    }

    private fun migrateModels() {
        val legacyModelsDir = File(layout.appFilesDir, "models")
        if (!legacyModelsDir.isDirectory) return
        legacyModelsDir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.endsWith(".downloading") && !it.name.endsWith(".tmp") }
            .forEach { source ->
                val target = File(layout.modelsDir, source.name)
                if (!target.isFile || target.length() < source.length()) {
                    copyThenVerify(source, target)
                }
            }
    }

    private fun migrateMedia() {
        val categories = listOf(
            StorageLayout.PHOTO_RECORDS_DIR to { id: String -> StorageLayout.photoMetadataAad(id) },
            StorageLayout.VIDEO_RECORDS_DIR to { id: String -> StorageLayout.videoMetadataAad(id) },
            StorageLayout.AUDIO_RECORDS_DIR to { id: String -> StorageLayout.audioMetadataAad(id) }
        )

        for (legacyRoot in legacyDataRoots()) {
            for ((category, aadBuilder) in categories) {
                val sourceCategoryDir = File(legacyRoot, category)
                if (!sourceCategoryDir.isDirectory) continue
                val targetCategoryDir = File(layout.filesDir, category)

                sourceCategoryDir.walkTopDown()
                    .filter { it.isFile }
                    .forEach { sourceFile ->
                        val relPath = sourceFile.relativeTo(sourceCategoryDir).path
                        val fileName = sourceFile.name
                        if (fileName.endsWith(".pending") || fileName.endsWith(".tmp")) return@forEach

                        if (fileName.endsWith(".json", ignoreCase = true)) {
                            val recordId = sourceFile.nameWithoutExtension
                            val relParent = File(relPath).parent
                            val targetDir = if (relParent != null) File(targetCategoryDir, relParent) else targetCategoryDir
                            val targetMeta = File(targetDir, "$recordId.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
                            if (!targetMeta.isFile) {
                                val rawText = runCatching { sourceFile.readText(Charsets.UTF_8) }.getOrNull()
                                if (!rawText.isNullOrBlank()) {
                                    encryptedStore.writeText(targetMeta, rawText, aadBuilder(recordId))
                                }
                            }
                        } else {
                            val targetFile = File(targetCategoryDir, relPath)
                            if (!targetFile.isFile || targetFile.length() != sourceFile.length()) {
                                copyThenVerify(sourceFile, targetFile)
                            }
                        }
                    }
            }
        }
    }

    private fun migrateCatalog() {
        val legacyRoots = legacyDataRoots()

        // 1. Consolidate & encrypt user species discoveries
        val existingDiscoveries = readEncryptedDiscoveries()
        val legacyDiscoveries = legacyRoots.flatMap { root ->
            readPlaintextJsonList<UserSpeciesDiscovery>(
                File(root, "user_species_discoveries.json"),
                object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
            )
        }
        if (existingDiscoveries.isNotEmpty() || legacyDiscoveries.isNotEmpty()) {
            val merged = mergeDiscoveries(existingDiscoveries, legacyDiscoveries)
            encryptedStore.writeText(layout.discoveriesFile, gson.toJson(merged), StorageLayout.AAD_DISCOVERIES)
        }

        // 2. Consolidate & encrypt recognition history
        val existingHistory = readEncryptedHistory()
        val legacyHistory = legacyRoots.flatMap { root ->
            readPlaintextJsonList<BirdNetRecognition>(
                File(root, "recognition_history.json"),
                object : TypeToken<List<BirdNetRecognition>>() {}.type
            )
        }
        if (existingHistory.isNotEmpty() || legacyHistory.isNotEmpty()) {
            val merged = (existingHistory + legacyHistory)
                .distinctBy { "${it.sourceType.orEmpty()}:${it.scientificName}" }
                .take(MAX_HISTORY_ITEMS)
            encryptedStore.writeText(
                layout.recognitionHistoryFile,
                gson.toJson(merged),
                StorageLayout.AAD_RECOGNITION_HISTORY
            )
        }

        // 3. Copy notification job directories before rewriting notification paths
        for (root in legacyRoots) {
            val legacyJobs = File(root, StorageLayout.NOTIFICATION_JOBS_DIR)
            if (!legacyJobs.isDirectory) continue
            legacyJobs.walkTopDown()
                .filter { it.isFile }
                .forEach { source ->
                    val rel = source.relativeTo(legacyJobs).path
                    val target = File(layout.notificationJobsDir, rel)
                    if (!target.isFile || target.length() != source.length()) {
                        copyThenVerify(source, target)
                    }
                }
        }

        // 4. Consolidate, rewrite absolute paths & encrypt notifications
        val existingNotifications = readEncryptedNotifications()
        val legacyNotifications = legacyRoots.flatMap { root ->
            readPlaintextJsonList<LocalNotification>(
                File(root, "notifications.json"),
                object : TypeToken<List<LocalNotification>>() {}.type
            ).map { entry -> rewriteNotificationPaths(entry, root) }
        }
        if (existingNotifications.isNotEmpty() || legacyNotifications.isNotEmpty()) {
            val merged = (existingNotifications + legacyNotifications)
                .distinctBy { it.id }
                .sortedByDescending { it.createdAt }
            encryptedStore.writeText(
                layout.notificationsFile,
                gson.toJson(merged),
                StorageLayout.AAD_NOTIFICATIONS
            )
        }
    }

    private fun migrateSettings() {
        val current = settingsStore.load()
        val legacy = legacyPreferences.read()
        if (!legacy.hasAnyData()) return

        val merged = LocalSettingsData(
            name = current.name ?: legacy.name?.trim()?.takeIf { it.isNotEmpty() },
            storageKey = current.storageKey ?: legacy.storageKey?.takeIf { it.isNotBlank() },
            language = if (current.name != null || current.termsAccepted) {
                current.language
            } else {
                legacy.language?.trim()?.lowercase()?.ifBlank { "pt" } ?: current.language
            },
            termsAccepted = current.termsAccepted || legacy.termsAccepted,
            termsRevision = current.termsRevision ?: legacy.termsRevision,
            termsAcceptedAtMillis = current.termsAcceptedAtMillis ?: legacy.termsAcceptedAtMillis,
            airTutorialSeen = current.airTutorialSeen || legacy.airTutorialSeen,
            notificationPermissionAsked = current.notificationPermissionAsked || legacy.notificationPermissionAsked
        )
        settingsStore.save(merged)
    }

    private fun cleanupLegacy() {
        val legacyTargets = listOf(
            File(layout.appFilesDir, "accounts"),
            File(layout.appFilesDir, "models"),
            File(layout.appFilesDir, StorageLayout.PHOTO_RECORDS_DIR),
            File(layout.appFilesDir, StorageLayout.VIDEO_RECORDS_DIR),
            File(layout.appFilesDir, StorageLayout.AUDIO_RECORDS_DIR),
            File(layout.appFilesDir, "user_species_discoveries.json"),
            File(layout.appFilesDir, "recognition_history.json"),
            File(layout.appFilesDir, "notifications.json"),
            File(layout.appFilesDir, StorageLayout.NOTIFICATION_JOBS_DIR),
            File(layout.appFilesDir, "today_species.json")
        )
        legacyTargets.forEach { target ->
            if (target.exists()) {
                target.deleteRecursively()
            }
        }
        legacyPreferences.clearAll()
    }

    internal fun rewriteNotificationPaths(entry: LocalNotification, legacyRoot: File): LocalNotification {
        val updatedMediaPath = entry.mediaPath?.let { rewritePath(it, legacyRoot) }
        val updatedAir = entry.airResult?.let { air ->
            StoredAirResult(
                summary = air.summary,
                photoPath = rewritePath(air.photoPath, legacyRoot),
                cropPath = air.cropPath?.let { rewritePath(it, legacyRoot) },
                videoPath = air.videoPath?.let { rewritePath(it, legacyRoot) }
            )
        }
        return entry.copy(mediaPath = updatedMediaPath, airResult = updatedAir)
    }

    private fun rewritePath(originalPath: String, legacyRoot: File): String {
        val mappings = listOf(
            File(legacyRoot, StorageLayout.NOTIFICATION_JOBS_DIR) to layout.notificationJobsDir,
            File(legacyRoot, StorageLayout.PHOTO_RECORDS_DIR) to layout.photoRecordsDir,
            File(legacyRoot, StorageLayout.VIDEO_RECORDS_DIR) to layout.videoRecordsDir,
            File(legacyRoot, StorageLayout.AUDIO_RECORDS_DIR) to layout.audioRecordsDir
        )
        val normalizedOriginal = File(originalPath).path
        for ((oldDir, newDir) in mappings) {
            val oldPrefix = oldDir.path
            if (normalizedOriginal == oldPrefix) return newDir.path
            val prefixWithSep = oldPrefix + File.separator
            if (normalizedOriginal.startsWith(prefixWithSep)) {
                val relative = normalizedOriginal.substring(prefixWithSep.length)
                return File(newDir, relative).path
            }
        }
        return originalPath
    }

    private fun readEncryptedDiscoveries(): List<UserSpeciesDiscovery> = runCatching {
        val text = encryptedStore.readText(layout.discoveriesFile, StorageLayout.AAD_DISCOVERIES, allowLegacyPlaintext = false)
            ?: return emptyList()
        gson.fromJson<List<UserSpeciesDiscovery>>(
            text,
            object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        ).orEmpty()
    }.getOrDefault(emptyList())

    private fun readEncryptedHistory(): List<BirdNetRecognition> = runCatching {
        val text = encryptedStore.readText(
            layout.recognitionHistoryFile,
            StorageLayout.AAD_RECOGNITION_HISTORY,
            allowLegacyPlaintext = false
        ) ?: return emptyList()
        gson.fromJson<List<BirdNetRecognition>>(
            text,
            object : TypeToken<List<BirdNetRecognition>>() {}.type
        ).orEmpty()
    }.getOrDefault(emptyList())

    private fun readEncryptedNotifications(): List<LocalNotification> = runCatching {
        val text = encryptedStore.readText(
            layout.notificationsFile,
            StorageLayout.AAD_NOTIFICATIONS,
            allowLegacyPlaintext = false
        ) ?: return emptyList()
        gson.fromJson<List<LocalNotification>>(
            text,
            object : TypeToken<List<LocalNotification>>() {}.type
        ).orEmpty()
    }.getOrDefault(emptyList())

    private fun <T> readPlaintextJsonList(file: File, type: java.lang.reflect.Type): List<T> {
        if (!file.isFile) return emptyList()
        return runCatching {
            gson.fromJson<List<T>>(file.readText(Charsets.UTF_8), type).orEmpty()
        }.getOrDefault(emptyList())
    }

    private fun copyThenVerify(source: File, target: File) {
        val parent = target.parentFile
        if (parent != null && !parent.isDirectory && !parent.mkdirs()) {
            throw IOException("Não foi possível criar diretório ${parent.absolutePath}")
        }
        val temp = File(parent ?: File("."), ".${target.name}.migrating")
        try {
            source.inputStream().use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                    output.flush()
                }
            }
            if (temp.length() != source.length()) {
                throw IOException("Cópia incompleta durante migração de ${source.name}")
            }
            EncryptedFileStore.atomicReplace(temp, target)
        } catch (e: Exception) {
            temp.delete()
            throw e
        }
    }

    private fun readState(): StorageState {
        if (!layout.storageStateFile.isFile) return StorageState()
        return runCatching {
            gson.fromJson(layout.storageStateFile.readText(Charsets.UTF_8), StorageState::class.java)
                ?: StorageState()
        }.getOrDefault(StorageState())
    }

    private fun recordPhase(current: StorageState, phase: String): StorageState {
        val next = current.copy(completedPhases = current.completedPhases + phase)
        writeState(next)
        return next
    }

    private fun writeState(state: StorageState) {
        EncryptedFileStore.atomicWriteRaw(
            layout.storageStateFile,
            gson.toJson(state).toByteArray(Charsets.UTF_8)
        )
    }

    companion object {
        const val CURRENT_STORAGE_VERSION = 1
        private const val MAX_HISTORY_ITEMS = 10

        const val PHASE_PREPARE_DIRS = "PREPARE_DIRS"
        const val PHASE_MIGRATE_MODELS = "MIGRATE_MODELS"
        const val PHASE_MIGRATE_MEDIA = "MIGRATE_MEDIA"
        const val PHASE_MIGRATE_CATALOG = "MIGRATE_CATALOG"
        const val PHASE_MIGRATE_SETTINGS = "MIGRATE_SETTINGS"
        const val PHASE_CLEANUP_LEGACY = "CLEANUP_LEGACY"

        val ALL_PHASES = setOf(
            PHASE_PREPARE_DIRS,
            PHASE_MIGRATE_MODELS,
            PHASE_MIGRATE_MEDIA,
            PHASE_MIGRATE_CATALOG,
            PHASE_MIGRATE_SETTINGS,
            PHASE_CLEANUP_LEGACY
        )

        fun mergeDiscoveries(
            base: List<UserSpeciesDiscovery>,
            incoming: List<UserSpeciesDiscovery>
        ): List<UserSpeciesDiscovery> {
            val grouped = (base + incoming)
                .filter { it.scientificName.isNotBlank() }
                .groupBy { it.scientificName.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") }

            return grouped.values.map { entries ->
                val first = entries.minByOrNull { it.firstObservedAtMillis } ?: entries.first()
                val bestCommonName = entries.firstOrNull {
                    it.commonName.isNotBlank() && !it.commonName.equals(it.scientificName, ignoreCase = true)
                }?.commonName ?: first.commonName

                val mergedSources = entries
                    .flatMap { it.sources }
                    .groupBy { it.sourceType }
                    .values
                    .map { group -> group.minByOrNull { it.firstObservedAtMillis } ?: group.first() }
                    .sortedBy { it.firstObservedAtMillis }

                val mergedLocations = entries
                    .flatMap { it.recordedLocations() }
                    .distinctBy { it.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ") }

                val bestPrimaryLocation = first.locationName?.takeIf { it.isNotBlank() }
                    ?: mergedLocations.firstOrNull()

                UserSpeciesDiscovery(
                    scientificName = first.scientificName,
                    commonName = bestCommonName,
                    firstObservedAtMillis = first.firstObservedAtMillis,
                    locationName = bestPrimaryLocation,
                    sources = mergedSources,
                    locations = mergedLocations.takeIf { it.isNotEmpty() }
                )
            }.sortedBy { it.firstObservedAtMillis }
        }
    }
}
