package br.edu.iffar.biovision.data.local.storage

import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.backup.BackupExportOptions
import br.edu.iffar.biovision.data.local.backup.CatalogBackupManager
import br.edu.iffar.biovision.data.local.backup.ImportMode
import br.edu.iffar.biovision.data.local.discovery.DiscoverySource
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.notifications.LocalNotification
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.security.AesGcmEnvelope
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.SoftwareAesGcmCrypto
import br.edu.iffar.biovision.data.local.video.SavedVideoRepository
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageSecurityIntegrationTest {
    @get:Rule val temp = TemporaryFolder()
    private val gson = Gson()

    @Test
    fun freshInstallCreatesCanonicalTreeAndUserDataWipePreservesModels() {
        val appFiles = temp.newFolder("fresh_app_files")
        val layout = StorageLayout(appFiles)
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val emptyPrefs = object : LegacyPreferencesBridge {
            override fun read(): LegacyPreferencesData = LegacyPreferencesData()
            override fun clearAll() {}
        }

        val state = StorageMigrator(layout, crypto, emptyPrefs).migrateIfNeeded()
        assertEquals(StorageMigrator.CURRENT_STORAGE_VERSION, state.version)

        // Canonical biovision/{files,models,catalogo} tree and subdirectories
        assertTrue(layout.rootDir.isDirectory)
        assertEquals("biovision", layout.rootDir.name)
        assertTrue(layout.filesDir.isDirectory)
        assertEquals("files", layout.filesDir.name)
        assertTrue(layout.modelsDir.isDirectory)
        assertEquals("models", layout.modelsDir.name)
        assertTrue(layout.catalogoDir.isDirectory)
        assertEquals("catalogo", layout.catalogoDir.name)
        assertTrue(layout.backupsDir.isDirectory)
        assertTrue(layout.notificationJobsDir.isDirectory)

        // Seed downloaded models and user data
        val imageModel = File(layout.modelsDir, "biovision_species.onnx").apply {
            writeBytes(ByteArray(256) { 0x5A })
        }
        val videoModel = File(layout.modelsDir, "yolo11x.onnx").apply {
            writeBytes(ByteArray(256) { 0x3C })
        }
        SettingsStore(layout.userSettingsFile, crypto).save(LocalSettingsData(name = "Observador Campo"))
        File(layout.photoRecordsDir, "2026/12/sample.jpg").apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }

        // Simulate AppDataCleaner clearing user data (files/ and catalogo/) while preserving models/
        layout.filesDir.deleteRecursively()
        layout.catalogoDir.deleteRecursively()
        layout.ensureDirectories()

        assertTrue(layout.filesDir.isDirectory)
        assertTrue(layout.catalogoDir.isDirectory)
        assertFalse(layout.userSettingsFile.exists())
        assertEquals(0L, layout.calculateMediaSizeBytes())

        // Models MUST be preserved intact
        assertTrue(imageModel.isFile)
        assertTrue(videoModel.isFile)
        assertEquals(256L, imageModel.length())
        assertEquals(256L, videoModel.length())
    }

    @Test
    fun allSensitiveUserFilesAndMediaSidecarsAreEncryptedAtRestWithoutPlaintextLeakage() {
        val appFiles = temp.newFolder("encrypted_at_rest")
        val layout = StorageLayout(appFiles).apply { ensureDirectories() }
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val encStore = EncryptedFileStore(crypto)

        val sensitiveUserName = "Dra. Mariana Dornelles"
        val sensitiveSpecies = "Aburria jacutinga"
        val sensitiveCommon = "Jacutinga-da-mata"
        val sensitiveLocation = "Parque Estadual do Turvo, Derrubadas, RS"
        val sensitiveNotifMsg = "Nova observacao rara confirmada"

        // 1. Settings
        SettingsStore(layout.userSettingsFile, crypto).save(
            LocalSettingsData(
                name = sensitiveUserName,
                language = "pt",
                termsAccepted = true,
                termsRevision = "rev-qa-2026"
            )
        )

        // 2. Discoveries
        encStore.writeText(
            layout.discoveriesFile,
            gson.toJson(
                listOf(
                    UserSpeciesDiscovery(
                        scientificName = sensitiveSpecies,
                        commonName = sensitiveCommon,
                        firstObservedAtMillis = 1735300000000L,
                        locationName = sensitiveLocation,
                        sources = listOf(DiscoverySource("image", "biovision_species_v1", 1735300000000L, sensitiveLocation))
                    )
                )
            ),
            StorageLayout.AAD_DISCOVERIES
        )

        // 3. Recognition history
        encStore.writeText(
            layout.recognitionHistoryFile,
            gson.toJson(listOf(BirdNetRecognition(sensitiveSpecies, sensitiveCommon, 97, sourceType = "audio"))),
            StorageLayout.AAD_RECOGNITION_HISTORY
        )

        // 4. Notifications
        encStore.writeText(
            layout.notificationsFile,
            gson.toJson(
                listOf(
                    LocalNotification(
                        kind = "discovery",
                        title = sensitiveCommon,
                        message = sensitiveNotifMsg,
                        scientificName = sensitiveSpecies,
                        locationName = sensitiveLocation
                    )
                )
            ),
            StorageLayout.AAD_NOTIFICATIONS
        )

        // 5. Photo, Video, and Audio encrypted sidecars (.meta.enc)
        val rawPhoto = temp.newFile("qa_photo.jpg").apply { writeBytes(ByteArray(128) { 7 }) }
        val savedPhoto = SavedPhotoRepository(layout.filesDir, crypto).save(
            rawPhoto,
            listOf(PhotoRecognition(sensitiveSpecies, sensitiveCommon, 96)),
            sensitiveLocation
        )

        val rawVideo = temp.newFile("qa_video.mp4").apply { writeBytes(ByteArray(160) { 11 }) }
        val savedVideo = SavedVideoRepository(layout.filesDir, crypto).save(
            rawVideo,
            listOf(PhotoRecognition(sensitiveSpecies, sensitiveCommon, 91)),
            sensitiveLocation
        )

        val rawAudio = temp.newFile("qa_audio.wav").apply { writeBytes(ByteArray(200) { 13 }) }
        val savedAudio = SavedAudioRepository(layout.filesDir, crypto).save(
            rawAudio,
            listOf(BirdNetRecognition(sensitiveSpecies, sensitiveCommon, 94)),
            sensitiveLocation
        )

        val photoMeta = File(savedPhoto.file.parentFile, "${savedPhoto.id}.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        val videoMeta = File(savedVideo.file.parentFile, "${savedVideo.id}.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")
        val audioMeta = File(savedAudio.file.parentFile, "${savedAudio.id}.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}")

        val encryptedFiles = listOf(
            layout.userSettingsFile,
            layout.discoveriesFile,
            layout.recognitionHistoryFile,
            layout.notificationsFile,
            photoMeta,
            videoMeta,
            audioMeta
        )

        val forbiddenPlaintextTokens = listOf(
            sensitiveUserName,
            "Mariana",
            sensitiveSpecies,
            "Aburria",
            sensitiveCommon,
            sensitiveLocation,
            "Derrubadas",
            sensitiveNotifMsg
        )

        encryptedFiles.forEach { file ->
            assertTrue("Expected encrypted file to exist: ${file.absolutePath}", file.isFile)
            val diskBytes = file.readBytes()
            assertTrue("File does not start with BVE1 envelope: ${file.name}", AesGcmEnvelope.isEnvelope(diskBytes))
            val utf8View = diskBytes.toString(Charsets.UTF_8)
            val isoView = diskBytes.toString(Charsets.ISO_8859_1)
            forbiddenPlaintextTokens.forEach { secret ->
                assertFalse("Plaintext leak ('$secret') in ${file.name}", utf8View.contains(secret))
                assertFalse("Plaintext leak ('$secret') in ${file.name}", isoView.contains(secret))
            }
        }

        // Confirm no plaintext .json sidecars exist anywhere under biovision/files/
        val plaintextSidecars = layout.filesDir.walkTopDown()
            .filter { it.isFile && it.extension.equals("json", ignoreCase = true) }
            .toList()
        assertTrue("Unexpected plaintext JSON sidecars: $plaintextSidecars", plaintextSidecars.isEmpty())

        // Confirm decryption roundtrip works for all media repositories
        assertEquals(sensitiveLocation, SavedPhotoRepository(layout.filesDir, crypto).all().single().locationName)
        assertEquals(sensitiveLocation, SavedVideoRepository(layout.filesDir, crypto).all().single().locationName)
        assertEquals(sensitiveLocation, SavedAudioRepository(layout.filesDir, crypto).all().single().locationName)
    }

    @Test
    fun endToEndExportWipeAndImportRestoresEverythingWithoutPassword() {
        runFullExportWipeImportCycle(password = null)
    }

    @Test
    fun endToEndExportWipeAndImportRestoresEverythingWithPassword() {
        runFullExportWipeImportCycle(password = "BioVision#QA2026!".toCharArray())
    }

    private fun runFullExportWipeImportCycle(password: CharArray?) {
        val label = if (password == null) "plain" else "protected"
        val appFiles = temp.newFolder("e2e_$label")
        val layout = StorageLayout(appFiles).apply { ensureDirectories() }
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val encStore = EncryptedFileStore(crypto)

        // Seed models (must survive wipe + import)
        val modelFile = File(layout.modelsDir, "biovision_species.onnx").apply {
            writeBytes(ByteArray(64) { 0x42 })
        }

        // Seed settings, discoveries, history, photo, video, audio
        SettingsStore(layout.userSettingsFile, crypto).save(
            LocalSettingsData(
                name = "Prof. Carlos Mendes",
                language = "pt",
                termsAccepted = true,
                termsRevision = "rev-e2e",
                termsAcceptedAtMillis = 1735300000000L,
                airTutorialSeen = true,
                notificationPermissionAsked = true
            )
        )
        val initialDiscoveries = listOf(
            UserSpeciesDiscovery(
                scientificName = "Ramphastos toco",
                commonName = "Tucano-toco",
                firstObservedAtMillis = 1735300001000L,
                locationName = "Frederico Westphalen, RS",
                sources = listOf(DiscoverySource("image", "biovision_species_v1", 1735300001000L, "Frederico Westphalen, RS"))
            ),
            UserSpeciesDiscovery(
                scientificName = "Pitangus sulphuratus",
                commonName = "Bem-te-vi",
                firstObservedAtMillis = 1735300002000L,
                locationName = "Ijuí, RS",
                sources = listOf(DiscoverySource("audio", "birdnet", 1735300002000L, "Ijuí, RS"))
            )
        )
        val initialHistory = listOf(
            BirdNetRecognition("Ramphastos toco", "Tucano-toco", 96, sourceType = "image"),
            BirdNetRecognition("Pitangus sulphuratus", "Bem-te-vi", 92, sourceType = "audio")
        )
        encStore.writeText(layout.discoveriesFile, gson.toJson(initialDiscoveries), StorageLayout.AAD_DISCOVERIES)
        encStore.writeText(layout.recognitionHistoryFile, gson.toJson(initialHistory), StorageLayout.AAD_RECOGNITION_HISTORY)

        val photoBytes = ByteArray(180) { (it * 3).toByte() }
        val videoBytes = ByteArray(240) { (it * 5).toByte() }
        val audioBytes = ByteArray(220) { (it * 7).toByte() }

        val srcPhoto = temp.newFile("e2e_${label}_photo.jpg").apply { writeBytes(photoBytes) }
        val srcVideo = temp.newFile("e2e_${label}_video.mp4").apply { writeBytes(videoBytes) }
        val srcAudio = temp.newFile("e2e_${label}_audio.wav").apply { writeBytes(audioBytes) }

        SavedPhotoRepository(layout.filesDir, crypto).save(
            srcPhoto, listOf(PhotoRecognition("Ramphastos toco", "Tucano-toco", 96)), "Frederico Westphalen, RS"
        )
        SavedVideoRepository(layout.filesDir, crypto).save(
            srcVideo, listOf(PhotoRecognition("Ramphastos toco", "Tucano-toco", 90)), "Palmeira das Missões, RS"
        )
        SavedAudioRepository(layout.filesDir, crypto).save(
            srcAudio, listOf(BirdNetRecognition("Pitangus sulphuratus", "Bem-te-vi", 92)), "Ijuí, RS"
        )

        // 1. Export .bvbackup to external location (simulating SAF export outside app data dir)
        val externalBackup = File(temp.root, "external_backup_$label.bvbackup")
        val manager = CatalogBackupManager(layout, crypto, kdfIterations = 2000)
        val exported = manager.exportToFile(
            externalBackup,
            BackupExportOptions(includeMedia = true, password = password?.copyOf())
        )
        assertTrue(externalBackup.isFile && externalBackup.length() > 0)
        assertEquals(password != null, exported.manifest.protected)
        assertEquals(2, exported.manifest.counts.discoveries)
        assertEquals(2, exported.manifest.counts.recognitionHistory)
        assertEquals(1, exported.manifest.counts.photos)
        assertEquals(1, exported.manifest.counts.videos)
        assertEquals(1, exported.manifest.counts.audios)

        // 2. Total wipe of local user data (biovision/files and biovision/catalogo)
        layout.filesDir.deleteRecursively()
        layout.catalogoDir.deleteRecursively()
        layout.ensureDirectories()

        assertFalse(layout.userSettingsFile.exists())
        assertFalse(layout.discoveriesFile.exists())
        assertFalse(layout.recognitionHistoryFile.exists())
        assertTrue(SavedPhotoRepository(layout.filesDir, crypto).all().isEmpty())
        assertTrue(SavedVideoRepository(layout.filesDir, crypto).all().isEmpty())
        assertTrue(SavedAudioRepository(layout.filesDir, crypto).all().isEmpty())
        assertTrue("Models must survive local data wipe", modelFile.isFile)

        // 3. Import .bvbackup back into the wiped directory
        val imported = manager.importFromFile(
            packageFile = externalBackup,
            mode = ImportMode.REPLACE,
            password = password?.copyOf()
        )
        assertEquals(2, imported.discoveriesCount)
        assertEquals(2, imported.recognitionHistoryCount)
        assertEquals(3, imported.importedMediaCount)

        // Verify settings restored and re-encrypted at rest
        assertTrue(AesGcmEnvelope.isEnvelope(layout.userSettingsFile.readBytes()))
        val restoredSettings = SettingsStore(layout.userSettingsFile, crypto).load()
        assertEquals("Prof. Carlos Mendes", restoredSettings.name)
        assertEquals("pt", restoredSettings.language)
        assertTrue(restoredSettings.airTutorialSeen)

        // Verify discoveries and history restored
        val restoredDiscoveries: List<UserSpeciesDiscovery> = gson.fromJson(
            encStore.readText(layout.discoveriesFile, StorageLayout.AAD_DISCOVERIES, false)!!,
            object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        )
        assertEquals(2, restoredDiscoveries.size)
        assertEquals(
            setOf("Ramphastos toco", "Pitangus sulphuratus"),
            restoredDiscoveries.map { it.scientificName }.toSet()
        )

        val restoredHistory: List<BirdNetRecognition> = gson.fromJson(
            encStore.readText(layout.recognitionHistoryFile, StorageLayout.AAD_RECOGNITION_HISTORY, false)!!,
            object : TypeToken<List<BirdNetRecognition>>() {}.type
        )
        assertEquals(2, restoredHistory.size)

        // Verify photo, video, audio bytes and encrypted metadata restored
        val restoredPhoto = SavedPhotoRepository(layout.filesDir, crypto).all().single()
        assertArrayEquals(photoBytes, restoredPhoto.file.readBytes())
        assertEquals("Frederico Westphalen, RS", restoredPhoto.locationName)

        val restoredVideo = SavedVideoRepository(layout.filesDir, crypto).all().single()
        assertArrayEquals(videoBytes, restoredVideo.file.readBytes())
        assertEquals("Palmeira das Missões, RS", restoredVideo.locationName)

        val restoredAudio = SavedAudioRepository(layout.filesDir, crypto).all().single()
        assertArrayEquals(audioBytes, restoredAudio.file.readBytes())
        assertEquals("Ijuí, RS", restoredAudio.locationName)

        // Models remain untouched after full round-trip
        assertTrue(modelFile.isFile)
        assertEquals(64L, modelFile.length())
    }
}
