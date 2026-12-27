package br.edu.iffar.biovision.data.local.storage

import br.edu.iffar.biovision.data.local.air.AirCount
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.discovery.DiscoverySource
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.notifications.LocalNotification
import br.edu.iffar.biovision.data.local.notifications.StoredAirResult
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.security.AesGcmEnvelope
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.SoftwareAesGcmCrypto
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class StorageMigratorTest {
    @get:Rule val temp = TemporaryFolder()
    private val gson = Gson()

    private class FakeLegacyPrefs(var data: LegacyPreferencesData) : LegacyPreferencesBridge {
        var cleared = false
        override fun read(): LegacyPreferencesData = data
        override fun clearAll() {
            cleared = true
            data = LegacyPreferencesData()
        }
    }

    @Test
    fun migratesLegacyModelsMediaCatalogNotificationsAndSettingsWithEncryptionAndPathRewrite() {
        val appFiles = temp.newFolder("files")
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val layout = StorageLayout(appFiles)

        // 1. Legacy models (plus a partial .downloading that must be ignored)
        val legacyModels = File(appFiles, "models").apply { mkdirs() }
        File(legacyModels, "biovision_species.onnx").writeBytes(ByteArray(128) { 42 })
        File(legacyModels, "yolo11x.onnx.job1.downloading").writeBytes(ByteArray(64) { 1 })

        // 2. Legacy account directory with photo, audio, discoveries, history, notifications & job dir
        val legacyAccount = File(appFiles, "accounts/a1b2c3d4e5f6").apply { mkdirs() }
        val photoFile = File(legacyAccount, "photo_records/2026/09/biovision_photo_100_abc.jpg").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        }
        File(photoFile.parentFile, "biovision_photo_100_abc.json").writeText(
            gson.toJson(
                mapOf(
                    "createdAt" to 1000L,
                    "recognitions" to listOf(PhotoRecognition("Ramphastos toco", "Tucano-toco", 94)),
                    "locationName" to "Frederico Westphalen, RS"
                )
            )
        )

        val audioFile = File(legacyAccount, "audio_records/2026/09/biovision_200_def.wav").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(120) { 9 })
        }
        File(audioFile.parentFile, "biovision_200_def.json").writeText(
            gson.toJson(
                mapOf(
                    "createdAt" to 2000L,
                    "recognitions" to listOf(BirdNetRecognition("Turdus rufiventris", "Sabiá-laranjeira", 88)),
                    "locationName" to "Santa Maria, RS"
                )
            )
        )

        File(legacyAccount, "user_species_discoveries.json").writeText(
            gson.toJson(
                listOf(
                    UserSpeciesDiscovery(
                        scientificName = "Ramphastos toco",
                        commonName = "Tucano-toco",
                        firstObservedAtMillis = 1000L,
                        locationName = "Frederico Westphalen, RS",
                        sources = listOf(DiscoverySource("image", "biovision_species_v1", 1000L, "Frederico Westphalen, RS"))
                    )
                )
            )
        )
        File(legacyAccount, "recognition_history.json").writeText(
            gson.toJson(listOf(BirdNetRecognition("Ramphastos toco", "Tucano-toco", 94, sourceType = "image")))
        )

        val jobId = UUID.randomUUID().toString()
        val jobResultPhoto = File(legacyAccount, "notification_jobs/$jobId/result/contagem.jpg").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        File(legacyAccount, "notifications.json").writeText(
            gson.toJson(
                listOf(
                    LocalNotification(
                        id = jobId,
                        kind = "air",
                        title = "Contagem AIR pronta",
                        message = "Bovinos: 3",
                        mediaPath = photoFile.absolutePath,
                        airResult = StoredAirResult(
                            summary = AirCount("Bovinos", 3, 91, false),
                            photoPath = jobResultPhoto.absolutePath,
                            cropPath = null,
                            videoPath = null
                        )
                    )
                )
            )
        )

        val legacyPrefs = FakeLegacyPrefs(
            LegacyPreferencesData(
                name = "João Silva",
                storageKey = "a1b2c3d4e5f6",
                language = "pt",
                termsAccepted = true,
                termsRevision = "rev-2026",
                termsAcceptedAtMillis = 5000L,
                airTutorialSeen = true,
                notificationPermissionAsked = true
            )
        )

        val migrator = StorageMigrator(layout, crypto, legacyPrefs)
        val state = migrator.migrateIfNeeded()

        assertEquals(StorageMigrator.CURRENT_STORAGE_VERSION, state.version)
        assertTrue(legacyPrefs.cleared)

        // Legacy artifacts cleaned up
        assertFalse(File(appFiles, "accounts").exists())
        assertFalse(File(appFiles, "models").exists())

        // Models migrated (and .downloading ignored)
        assertTrue(File(layout.modelsDir, "biovision_species.onnx").isFile)
        assertFalse(File(layout.modelsDir, "yolo11x.onnx.job1.downloading").exists())

        // Media migrated with encrypted .meta.enc sidecars and no plaintext .json
        val photos = SavedPhotoRepository(layout.filesDir, crypto).all()
        assertEquals(1, photos.size)
        assertEquals("Frederico Westphalen, RS", photos.single().locationName)
        assertEquals("Ramphastos toco", photos.single().recognitions.single().scientificName)
        val photoMetaEnc = File(photos.single().file.parentFile, "${photos.single().id}.meta.enc")
        assertTrue(photoMetaEnc.isFile)
        assertTrue(AesGcmEnvelope.isEnvelope(photoMetaEnc.readBytes()))
        assertFalse(photoMetaEnc.readBytes().toString(Charsets.UTF_8).contains("Frederico"))
        assertFalse(File(photos.single().file.parentFile, "${photos.single().id}.json").exists())

        val audios = SavedAudioRepository(layout.filesDir, crypto).all()
        assertEquals(1, audios.size)
        assertEquals("Santa Maria, RS", audios.single().locationName)

        // Catalog files encrypted at rest
        val encStore = EncryptedFileStore(crypto)
        assertTrue(AesGcmEnvelope.isEnvelope(layout.discoveriesFile.readBytes()))
        assertFalse(layout.discoveriesFile.readBytes().toString(Charsets.UTF_8).contains("Ramphastos"))
        val discoveriesJson = encStore.readText(layout.discoveriesFile, StorageLayout.AAD_DISCOVERIES, false)!!
        val discoveries = gson.fromJson<List<UserSpeciesDiscovery>>(
            discoveriesJson,
            object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        )
        assertEquals(1, discoveries.size)
        assertEquals("Ramphastos toco", discoveries.single().scientificName)

        // Notifications paths rewritten to biovision/catalogo/notification_jobs and biovision/files
        val notifJson = encStore.readText(layout.notificationsFile, StorageLayout.AAD_NOTIFICATIONS, false)!!
        val notifications = gson.fromJson<List<LocalNotification>>(
            notifJson,
            object : TypeToken<List<LocalNotification>>() {}.type
        )
        val migratedNotif = notifications.single()
        val expectedJobPhoto = File(layout.notificationJobsDir, "$jobId/result/contagem.jpg")
        assertTrue(expectedJobPhoto.isFile)
        assertEquals(expectedJobPhoto.path, migratedNotif.airResult!!.photoPath)
        assertEquals(photos.single().file.path, migratedNotif.mediaPath)

        // Settings encrypted in user_settings.enc
        val migratedSettings = SettingsStore(layout.userSettingsFile, crypto).load()
        assertEquals("João Silva", migratedSettings.name)
        assertTrue(migratedSettings.termsAccepted)
        assertTrue(migratedSettings.airTutorialSeen)
        assertTrue(migratedSettings.notificationPermissionAsked)

        // Idempotence: running again keeps everything intact
        migrator.migrateIfNeeded()
        assertEquals(1, SavedPhotoRepository(layout.filesDir, crypto).all().size)
        assertEquals("João Silva", SettingsStore(layout.userSettingsFile, crypto).load().name)
    }

    @Test
    fun resumesCleanlyAfterSimulatedMidMigrationCrashWithoutDataLoss() {
        val appFiles = temp.newFolder("files_crash")
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val layout = StorageLayout(appFiles)
        layout.ensureDirectories()

        // Legacy data still present on disk
        val legacyAccount = File(appFiles, "accounts/deadbeef").apply { mkdirs() }
        File(legacyAccount, "user_species_discoveries.json").writeText(
            gson.toJson(
                listOf(
                    UserSpeciesDiscovery("Pitangus sulphuratus", "Bem-te-vi", 1234L, "Curitiba, PR")
                )
            )
        )

        // Simulate crash after PREPARE_DIRS and MIGRATE_MODELS
        layout.storageStateFile.writeText(
            gson.toJson(
                StorageState(
                    version = 0,
                    completedPhases = setOf(StorageMigrator.PHASE_PREPARE_DIRS, StorageMigrator.PHASE_MIGRATE_MODELS)
                )
            )
        )

        val legacyPrefs = FakeLegacyPrefs(LegacyPreferencesData(name = "Biologo", language = "pt"))
        val state = StorageMigrator(layout, crypto, legacyPrefs).migrateIfNeeded()

        assertEquals(StorageMigrator.CURRENT_STORAGE_VERSION, state.version)
        assertEquals("Biologo", SettingsStore(layout.userSettingsFile, crypto).load().name)
        val json = EncryptedFileStore(crypto).readText(layout.discoveriesFile, StorageLayout.AAD_DISCOVERIES, false)!!
        assertTrue(json.contains("Pitangus sulphuratus"))
        assertFalse(File(appFiles, "accounts").exists())
    }
}
