package br.edu.iffar.biovision.data.local.backup

import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.discovery.DiscoverySource
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.discovery.recordedLocations
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.SoftwareAesGcmCrypto
import br.edu.iffar.biovision.data.local.storage.LocalSettingsData
import br.edu.iffar.biovision.data.local.storage.SettingsStore
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class CatalogBackupManagerTest {
    @get:Rule val temp = TemporaryFolder()
    private val gson = Gson()

    private fun seedDevice(
        rootName: String,
        userName: String,
        discoveries: List<UserSpeciesDiscovery>,
        history: List<BirdNetRecognition>,
        addPhoto: Boolean = false,
        addAudio: Boolean = false
    ): Pair<StorageLayout, SoftwareAesGcmCrypto> {
        val layout = StorageLayout(temp.newFolder(rootName)).apply { ensureDirectories() }
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val encStore = EncryptedFileStore(crypto)

        SettingsStore(layout.userSettingsFile, crypto).save(
            LocalSettingsData(
                name = userName,
                language = "pt",
                termsAccepted = true,
                termsRevision = "rev-1",
                termsAcceptedAtMillis = 1000L,
                airTutorialSeen = true
            )
        )
        encStore.writeText(layout.discoveriesFile, gson.toJson(discoveries), StorageLayout.AAD_DISCOVERIES)
        encStore.writeText(layout.recognitionHistoryFile, gson.toJson(history), StorageLayout.AAD_RECOGNITION_HISTORY)

        if (addPhoto) {
            val rawPhoto = temp.newFile("src_photo_$rootName.jpg").apply {
                writeBytes(ByteArray(256) { (it % 127).toByte() })
            }
            SavedPhotoRepository(layout.filesDir, crypto).save(
                rawPhoto,
                listOf(PhotoRecognition("Ramphastos toco", "Tucano-toco", 95)),
                "Erval Seco, RS"
            )
        }
        if (addAudio) {
            val rawAudio = temp.newFile("src_audio_$rootName.wav").apply {
                writeBytes(ByteArray(300) { (it % 99).toByte() })
            }
            SavedAudioRepository(layout.filesDir, crypto).save(
                rawAudio,
                listOf(BirdNetRecognition("Turdus rufiventris", "Sabiá-laranjeira", 91)),
                "Santa Maria, RS"
            )
        }
        return layout to crypto
    }

    private fun readDiscoveries(layout: StorageLayout, crypto: SoftwareAesGcmCrypto): List<UserSpeciesDiscovery> {
        val json = EncryptedFileStore(crypto).readText(layout.discoveriesFile, StorageLayout.AAD_DISCOVERIES, false)
            ?: return emptyList()
        return gson.fromJson(json, object : TypeToken<List<UserSpeciesDiscovery>>() {}.type)
    }

    @Test
    fun passwordProtectedExportWithMediaRestoresCleanlyOnAnotherOfflineInstallation() {
        val (sourceLayout, sourceCrypto) = seedDevice(
            rootName = "device_a",
            userName = "Dra. Helena",
            discoveries = listOf(
                UserSpeciesDiscovery(
                    "Ramphastos toco",
                    "Tucano-toco",
                    1000L,
                    "Erval Seco, RS",
                    listOf(DiscoverySource("image", "biovision_species_v1", 1000L, "Erval Seco, RS"))
                )
            ),
            history = listOf(BirdNetRecognition("Ramphastos toco", "Tucano-toco", 95, sourceType = "image")),
            addPhoto = true,
            addAudio = true
        )
        val sourcePhotoBytes = SavedPhotoRepository(sourceLayout.filesDir, sourceCrypto).all().single().file.readBytes()
        val sourceAudioBytes = SavedAudioRepository(sourceLayout.filesDir, sourceCrypto).all().single().file.readBytes()

        val backupFile = File(sourceLayout.backupsDir, "export_protected.bvbackup")
        val sourceManager = CatalogBackupManager(sourceLayout, sourceCrypto, kdfIterations = 2000)
        val exported = sourceManager.exportToFile(
            backupFile,
            BackupExportOptions(includeMedia = true, password = "SenhaForte#2026".toCharArray())
        )
        assertTrue(exported.manifest.protected)
        assertTrue(exported.manifest.includesMedia)
        assertEquals(1, exported.manifest.counts.discoveries)
        assertEquals(1, exported.manifest.counts.photos)
        assertEquals(1, exported.manifest.counts.audios)

        // Fresh offline installation with a completely different device key
        val targetLayout = StorageLayout(temp.newFolder("device_b")).apply { ensureDirectories() }
        val targetCrypto = SoftwareAesGcmCrypto.withRandomKey()
        val targetManager = CatalogBackupManager(targetLayout, targetCrypto, kdfIterations = 2000)

        // Wrong password must fail cleanly
        assertThrows(BackupValidationException::class.java) {
            targetManager.importFromFile(backupFile, ImportMode.REPLACE, password = "Errada".toCharArray())
        }
        assertFalse(targetLayout.discoveriesFile.exists())

        // Correct password restores catalog, settings and media
        val result = targetManager.importFromFile(
            backupFile,
            ImportMode.REPLACE,
            password = "SenhaForte#2026".toCharArray()
        )
        assertEquals(1, result.discoveriesCount)
        assertEquals(2, result.importedMediaCount)
        assertEquals("Dra. Helena", SettingsStore(targetLayout.userSettingsFile, targetCrypto).load().name)
        assertEquals("Ramphastos toco", readDiscoveries(targetLayout, targetCrypto).single().scientificName)

        val restoredPhoto = SavedPhotoRepository(targetLayout.filesDir, targetCrypto).all().single()
        assertArrayEquals(sourcePhotoBytes, restoredPhoto.file.readBytes())
        assertEquals("Erval Seco, RS", restoredPhoto.locationName)

        val restoredAudio = SavedAudioRepository(targetLayout.filesDir, targetCrypto).all().single()
        assertArrayEquals(sourceAudioBytes, restoredAudio.file.readBytes())
        assertEquals("Santa Maria, RS", restoredAudio.locationName)
    }

    @Test
    fun mergeModeUnitesDiscoveriesAndPreservesExistingSettingsWhileReplaceOverwrites() {
        val (srcLayout, srcCrypto) = seedDevice(
            rootName = "merge_src",
            userName = "Visitante Backup",
            discoveries = listOf(
                UserSpeciesDiscovery(
                    "Ramphastos toco",
                    "Tucano-toco",
                    500L,
                    "Curitiba, PR",
                    listOf(DiscoverySource("audio", "BirdNET", 500L, "Curitiba, PR"))
                ),
                UserSpeciesDiscovery("Pitangus sulphuratus", "Bem-te-vi", 900L, "Ijuí, RS")
            ),
            history = listOf(BirdNetRecognition("Pitangus sulphuratus", "Bem-te-vi", 89, sourceType = "audio")),
            addPhoto = true
        )
        val backupFile = File(srcLayout.backupsDir, "plain.bvbackup")
        CatalogBackupManager(srcLayout, srcCrypto).exportToFile(
            backupFile,
            BackupExportOptions(includeMedia = true, password = null)
        )

        val (dstLayout, dstCrypto) = seedDevice(
            rootName = "merge_dst",
            userName = "Usuário Atual",
            discoveries = listOf(
                UserSpeciesDiscovery(
                    "Ramphastos toco",
                    "Tucano-toco",
                    1000L,
                    "Erval Seco, RS",
                    listOf(DiscoverySource("image", "BioVision", 1000L, "Erval Seco, RS"))
                )
            ),
            history = listOf(BirdNetRecognition("Ramphastos toco", "Tucano-toco", 94, sourceType = "image")),
            addAudio = true
        )

        val dstManager = CatalogBackupManager(dstLayout, dstCrypto)
        val mergeResult = dstManager.importFromFile(backupFile, ImportMode.MERGE)
        assertEquals(2, mergeResult.discoveriesCount)
        assertEquals(1, mergeResult.importedMediaCount)

        // Existing user name preserved in MERGE mode
        assertEquals("Usuário Atual", SettingsStore(dstLayout.userSettingsFile, dstCrypto).load().name)
        // Existing audio preserved AND imported photo added
        assertEquals(1, SavedAudioRepository(dstLayout.filesDir, dstCrypto).all().size)
        assertEquals(1, SavedPhotoRepository(dstLayout.filesDir, dstCrypto).all().size)

        // Merged Ramphastos toco keeps earliest timestamp (500L), both sources, and both locations
        val mergedTucano = readDiscoveries(dstLayout, dstCrypto).single { it.scientificName == "Ramphastos toco" }
        assertEquals(500L, mergedTucano.firstObservedAtMillis)
        assertEquals(setOf("image", "audio"), mergedTucano.sources.map { it.sourceType }.toSet())
        assertEquals(setOf("Erval Seco, RS", "Curitiba, PR"), mergedTucano.recordedLocations().toSet())

        // Now REPLACE mode overwrites settings and media cleanly
        dstManager.importFromFile(backupFile, ImportMode.REPLACE, currentTermsRevision = "rev-1")
        assertEquals("Visitante Backup", SettingsStore(dstLayout.userSettingsFile, dstCrypto).load().name)
        assertEquals(0, SavedAudioRepository(dstLayout.filesDir, dstCrypto).all().size)
        assertEquals(1, SavedPhotoRepository(dstLayout.filesDir, dstCrypto).all().size)
    }

    @Test
    fun rejectsCorruptedSha256ZipSlipAndUnsupportedSchemaVersion() {
        val (srcLayout, srcCrypto) = seedDevice(
            rootName = "integrity_src",
            userName = "Tester",
            discoveries = listOf(UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 1000L)),
            history = emptyList()
        )
        val backupFile = File(srcLayout.backupsDir, "valid.bvbackup")
        val manager = CatalogBackupManager(srcLayout, srcCrypto)
        manager.exportToFile(backupFile, BackupExportOptions(includeMedia = false))

        // 1. Tamper catalog.json inside ZIP so SHA-256 no longer matches manifest
        val tamperedZip = File(srcLayout.backupsDir, "tampered.bvbackup")
        rewriteZip(backupFile, tamperedZip) { name, bytes ->
            if (name == "catalog.json") {
                bytes.toString(Charsets.UTF_8).replace("Tester", "Hacker").toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }
        }
        assertThrows(BackupValidationException::class.java) {
            manager.inspect(tamperedZip)
        }

        // 2. Unsupported future formatVersion
        val futureZip = File(srcLayout.backupsDir, "future.bvbackup")
        rewriteZip(backupFile, futureZip) { name, bytes ->
            if (name == "manifest.json") {
                bytes.toString(Charsets.UTF_8).replace("\"formatVersion\":1", "\"formatVersion\":99").toByteArray(Charsets.UTF_8)
            } else {
                bytes
            }
        }
        assertThrows(BackupValidationException::class.java) {
            manager.inspect(futureZip)
        }

        // 3. Zip Slip attack entry
        val zipSlipFile = File(srcLayout.backupsDir, "slip.bvbackup")
        ZipOutputStream(FileOutputStream(zipSlipFile)).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.txt"))
            zos.write("boom".toByteArray())
            zos.closeEntry()
        }
        assertThrows(BackupValidationException::class.java) {
            manager.inspect(zipSlipFile)
        }
    }

    @Test
    fun rollsBackAtomicallyWhenCommitFailsMidTransaction() {
        val (srcLayout, srcCrypto) = seedDevice(
            rootName = "rb_src",
            userName = "Backup Novo",
            discoveries = listOf(UserSpeciesDiscovery("Pitangus sulphuratus", "Bem-te-vi", 500L)),
            history = emptyList()
        )
        val backupFile = File(srcLayout.backupsDir, "rb.bvbackup")
        CatalogBackupManager(srcLayout, srcCrypto).exportToFile(backupFile)

        val (dstLayout, dstCrypto) = seedDevice(
            rootName = "rb_dst",
            userName = "Original Seguro",
            discoveries = listOf(UserSpeciesDiscovery("Ramphastos toco", "Tucano-toco", 1000L)),
            history = listOf(BirdNetRecognition("Ramphastos toco", "Tucano-toco", 92, sourceType = "image"))
        )
        val dstManager = CatalogBackupManager(dstLayout, dstCrypto)

        assertThrows(IOException::class.java) {
            dstManager.importInternal(
                packageFile = backupFile,
                mode = ImportMode.REPLACE,
                onAfterCatalogCommit = { throw IOException("Falha simulada de disco durante commit") }
            )
        }

        // Live data must remain 100% identical to pre-import state
        assertEquals("Original Seguro", SettingsStore(dstLayout.userSettingsFile, dstCrypto).load().name)
        val surviving = readDiscoveries(dstLayout, dstCrypto)
        assertEquals(1, surviving.size)
        assertEquals("Ramphastos toco", surviving.single().scientificName)
    }

    private fun rewriteZip(source: File, target: File, transform: (String, ByteArray) -> ByteArray) {
        ZipInputStream(source.inputStream()).use { zis ->
            ZipOutputStream(FileOutputStream(target)).use { zos ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val data = zis.readBytes()
                    zos.putNextEntry(ZipEntry(entry.name))
                    zos.write(transform(entry.name, data))
                    zos.closeEntry()
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        }
    }
}
