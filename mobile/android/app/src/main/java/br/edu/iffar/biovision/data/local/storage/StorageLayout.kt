package br.edu.iffar.biovision.data.local.storage

import java.io.File

/**
 * Canonical directory hierarchy under private app storage:
 * <appFilesDir>/biovision/
 *   ├── files/      (user photos, videos, audios + encrypted .meta.enc sidecars)
 *   ├── models/     (downloaded ONNX AI models)
 *   └── catalogo/   (encrypted discoveries, history, notifications, settings + backups/)
 */
class StorageLayout(val appFilesDir: File) {
    val rootDir: File = File(appFilesDir, ROOT_FOLDER_NAME)
    val filesDir: File = File(rootDir, FILES_FOLDER_NAME)
    val modelsDir: File = File(rootDir, MODELS_FOLDER_NAME)
    val catalogoDir: File = File(rootDir, CATALOGO_FOLDER_NAME)

    val photoRecordsDir: File = File(filesDir, PHOTO_RECORDS_DIR)
    val videoRecordsDir: File = File(filesDir, VIDEO_RECORDS_DIR)
    val audioRecordsDir: File = File(filesDir, AUDIO_RECORDS_DIR)

    val backupsDir: File = File(catalogoDir, BACKUPS_FOLDER_NAME)
    val notificationJobsDir: File = File(catalogoDir, NOTIFICATION_JOBS_DIR)

    val userSettingsFile: File = File(catalogoDir, USER_SETTINGS_FILE)
    val discoveriesFile: File = File(catalogoDir, DISCOVERIES_FILE)
    val recognitionHistoryFile: File = File(catalogoDir, RECOGNITION_HISTORY_FILE)
    val notificationsFile: File = File(catalogoDir, NOTIFICATIONS_FILE)
    val contributionsHistoryFile: File = File(catalogoDir, CONTRIBUTIONS_HISTORY_FILE)
    val approvedContributionsFile: File = File(catalogoDir, APPROVED_CONTRIBUTIONS_FILE)
    val storageStateFile: File = File(catalogoDir, STORAGE_STATE_FILE)

    fun ensureDirectories() {
        listOf(
            rootDir,
            filesDir,
            modelsDir,
            catalogoDir,
            backupsDir,
            notificationJobsDir
        ).forEach { dir ->
            if (!dir.isDirectory) {
                dir.mkdirs()
            }
        }
    }

    fun calculateMediaSizeBytes(): Long {
        if (!filesDir.isDirectory) return 0L
        return filesDir.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    companion object {
        const val ROOT_FOLDER_NAME = "biovision"
        const val FILES_FOLDER_NAME = "files"
        const val MODELS_FOLDER_NAME = "models"
        const val CATALOGO_FOLDER_NAME = "catalogo"

        const val PHOTO_RECORDS_DIR = "photo_records"
        const val VIDEO_RECORDS_DIR = "video_records"
        const val AUDIO_RECORDS_DIR = "audio_records"

        const val BACKUPS_FOLDER_NAME = "backups"
        const val NOTIFICATION_JOBS_DIR = "notification_jobs"

        const val USER_SETTINGS_FILE = "user_settings.enc"
        const val DISCOVERIES_FILE = "user_species_discoveries.enc"
        const val RECOGNITION_HISTORY_FILE = "recognition_history.enc"
        const val NOTIFICATIONS_FILE = "notifications.enc"
        const val CONTRIBUTIONS_HISTORY_FILE = "contributions_history.enc"
        const val APPROVED_CONTRIBUTIONS_FILE = "approved_contributions.enc"
        const val STORAGE_STATE_FILE = "storage_state.json"
        const val ENCRYPTED_METADATA_EXTENSION = "meta.enc"

        const val AAD_USER_SETTINGS = "catalogo/user_settings"
        const val AAD_DISCOVERIES = "catalogo/user_species_discoveries"
        const val AAD_RECOGNITION_HISTORY = "catalogo/recognition_history"
        const val AAD_NOTIFICATIONS = "catalogo/notifications"
        const val AAD_CONTRIBUTIONS_HISTORY = "catalogo/contributions_history"
        const val AAD_APPROVED_CONTRIBUTIONS = "catalogo/approved_contributions"

        fun photoMetadataAad(recordId: String): String = "files/photo_records/$recordId"
        fun videoMetadataAad(recordId: String): String = "files/video_records/$recordId"
        fun audioMetadataAad(recordId: String): String = "files/audio_records/$recordId"
    }
}
