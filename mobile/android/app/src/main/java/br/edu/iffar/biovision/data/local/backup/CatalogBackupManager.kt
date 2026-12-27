package br.edu.iffar.biovision.data.local.backup

import br.edu.iffar.biovision.data.local.air.AirCount
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.security.ChunkedAesGcmStream
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.security.LocalCrypto
import br.edu.iffar.biovision.data.local.security.LocalCryptoException
import br.edu.iffar.biovision.data.local.security.Pbkdf2Sha256
import br.edu.iffar.biovision.data.local.security.SoftwareAesGcmCrypto
import br.edu.iffar.biovision.data.local.storage.LocalSettingsData
import br.edu.iffar.biovision.data.local.storage.SettingsStore
import br.edu.iffar.biovision.data.local.storage.StorageLayout
import br.edu.iffar.biovision.data.local.storage.StorageMigrator
import br.edu.iffar.biovision.data.local.video.SavedVideoRepository
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.reflect.TypeToken
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Exports and imports versioned .bvbackup archives under biovision/catalogo/backups/.
 * Supports SHA-256 integrity checks, optional PBKDF2-HMAC-SHA256 + AES-256-GCM encryption,
 * Zip Slip / Zip Bomb protection, and transactional Merge / Replace restoration with rollback.
 */
class CatalogBackupManager(
    private val layout: StorageLayout,
    private val crypto: LocalCrypto,
    private val appVersion: String = "1.0",
    private val kdfIterations: Int = Pbkdf2Sha256.DEFAULT_ITERATIONS
) {
    private val gson: Gson = GsonBuilder().create()
    private val encryptedStore = EncryptedFileStore(crypto)
    private val settingsStore = SettingsStore(layout.userSettingsFile, crypto)

    @Throws(IOException::class)
    fun exportToFile(
        destinationFile: File,
        options: BackupExportOptions = BackupExportOptions()
    ): BackupExportResult {
        layout.ensureDirectories()
        val password = options.password?.takeIf { it.isNotEmpty() }
        val isProtected = password != null

        if (options.includeMedia) {
            val requiredSpace = layout.calculateMediaSizeBytes() + MIN_FREE_SPACE_BUFFER_BYTES
            val available = layout.backupsDir.usableSpace
            if (available in 1 until requiredSpace) {
                throw IOException("Espaço insuficiente para gerar o backup com mídias.")
            }
        }

        val settings = settingsStore.load()
        val discoveries = loadDiscoveries()
        val history = loadRecognitionHistory()
        val photos = SavedPhotoRepository(layout.filesDir, crypto).all()
        val videos = SavedVideoRepository(layout.filesDir, crypto).all()
        val audios = SavedAudioRepository(layout.filesDir, crypto).all()

        val mediaRecords = mutableListOf<BackupMediaRecord>()
        photos.forEach { rec ->
            mediaRecords += BackupMediaRecord(
                id = rec.id,
                kind = KIND_PHOTO,
                relativeMediaPath = rec.file.relativeTo(layout.filesDir).invariantSeparatorsPath,
                createdAt = rec.createdAt,
                locationName = rec.locationName,
                photoRecognitions = rec.recognitions,
                airCount = rec.airCount
            )
        }
        videos.forEach { rec ->
            mediaRecords += BackupMediaRecord(
                id = rec.id,
                kind = KIND_VIDEO,
                relativeMediaPath = rec.file.relativeTo(layout.filesDir).invariantSeparatorsPath,
                relativeThumbPath = rec.thumbnailFile?.takeIf { it.isFile }
                    ?.relativeTo(layout.filesDir)?.invariantSeparatorsPath,
                createdAt = rec.createdAt,
                locationName = rec.locationName,
                photoRecognitions = rec.recognitions,
                airCount = rec.airCount
            )
        }
        audios.forEach { rec ->
            mediaRecords += BackupMediaRecord(
                id = rec.id,
                kind = KIND_AUDIO,
                relativeMediaPath = rec.file.relativeTo(layout.filesDir).invariantSeparatorsPath,
                createdAt = rec.createdAt,
                locationName = rec.locationName,
                audioRecognitions = rec.recognitions
            )
        }

        val now = System.currentTimeMillis()
        val payload = CatalogBackupPayload(
            schemaVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
            exportedAtMillis = now,
            settings = BackupSettingsPayload(
                name = settings.name,
                language = settings.language,
                termsAccepted = settings.termsAccepted,
                termsRevision = settings.termsRevision,
                termsAcceptedAtMillis = settings.termsAcceptedAtMillis,
                airTutorialSeen = settings.airTutorialSeen
            ),
            discoveries = discoveries,
            recognitionHistory = history,
            savedMedia = mediaRecords
        )

        val stagingDir = File(layout.backupsDir, "export_staging_${UUID.randomUUID()}").apply { mkdirs() }
        var derivedKey: ByteArray? = null
        try {
            val kdfInfo = if (isProtected) {
                val salt = Pbkdf2Sha256.generateSalt()
                derivedKey = Pbkdf2Sha256.deriveKey(password!!, salt, kdfIterations)
                BackupKdfInfo(
                    algorithm = Pbkdf2Sha256.ALGORITHM_NAME,
                    iterations = kdfIterations,
                    saltBase64 = Base64Compat.encode(salt)
                )
            } else {
                null
            }

            val stagedEntries = mutableListOf<Pair<String, File>>()
            val checksums = mutableListOf<BackupEntryChecksum>()

            val catalogPlainBytes = gson.toJson(payload).toByteArray(Charsets.UTF_8)
            val catalogEntryName = if (isProtected) ENTRY_CATALOG_ENC else ENTRY_CATALOG_JSON
            val catalogStagedFile = File(stagingDir, catalogEntryName)
            val catalogDiskBytes = if (isProtected) {
                SoftwareAesGcmCrypto(derivedKey!!).encrypt(catalogPlainBytes, CATALOG_AAD.toByteArray(Charsets.UTF_8))
            } else {
                catalogPlainBytes
            }
            catalogStagedFile.writeBytes(catalogDiskBytes)
            stagedEntries += catalogEntryName to catalogStagedFile
            checksums += BackupEntryChecksum(
                path = catalogEntryName,
                sha256 = sha256Hex(catalogStagedFile),
                sizeBytes = catalogStagedFile.length()
            )

            if (options.includeMedia) {
                val mediaFilesToPack = linkedSetOf<String>()
                mediaRecords.forEach { rec ->
                    mediaFilesToPack += rec.relativeMediaPath
                    rec.relativeThumbPath?.let { mediaFilesToPack += it }
                }
                for (relPath in mediaFilesToPack.sorted()) {
                    val source = resolveSafeChild(layout.filesDir, relPath)
                    if (!source.isFile) continue
                    val entryPath = if (isProtected) "$MEDIA_PREFIX$relPath.enc" else "$MEDIA_PREFIX$relPath"
                    val stagedTarget = resolveSafeChild(stagingDir, entryPath)
                    stagedTarget.parentFile?.mkdirs()
                    if (isProtected) {
                        source.inputStream().use { input ->
                            stagedTarget.outputStream().use { output ->
                                ChunkedAesGcmStream.encrypt(
                                    keyBytes = derivedKey!!,
                                    input = input,
                                    output = output,
                                    aad = mediaAad(relPath)
                                )
                            }
                        }
                    } else {
                        source.copyTo(stagedTarget, overwrite = true)
                    }
                    stagedEntries += entryPath to stagedTarget
                    checksums += BackupEntryChecksum(
                        path = entryPath,
                        sha256 = sha256Hex(stagedTarget),
                        sizeBytes = stagedTarget.length()
                    )
                }
            }

            val manifest = BackupManifest(
                format = BackupManifest.FORMAT_ID,
                formatVersion = BackupManifest.CURRENT_FORMAT_VERSION,
                schemaVersion = BackupManifest.CURRENT_SCHEMA_VERSION,
                appVersion = appVersion,
                createdAtMillis = now,
                protected = isProtected,
                includesMedia = options.includeMedia,
                kdf = kdfInfo,
                cipher = if (isProtected) BackupManifest.CIPHER_AES_256_GCM else null,
                counts = BackupCounts(
                    discoveries = discoveries.size,
                    recognitionHistory = history.size,
                    photos = photos.size,
                    videos = videos.size,
                    audios = audios.size
                ),
                entries = checksums.sortedBy { it.path }
            )

            destinationFile.parentFile?.mkdirs()
            val tempZip = File(destinationFile.parentFile ?: layout.backupsDir, ".${destinationFile.name}.${UUID.randomUUID()}.tmp")
            try {
                FileOutputStream(tempZip).use { fos ->
                    ZipOutputStream(fos).use { zos ->
                        val manifestBytes = gson.toJson(manifest).toByteArray(Charsets.UTF_8)
                        zos.putNextEntry(ZipEntry(ENTRY_MANIFEST))
                        zos.write(manifestBytes)
                        zos.closeEntry()

                        for ((entryName, stagedFile) in stagedEntries.sortedBy { it.first }) {
                            zos.putNextEntry(ZipEntry(entryName))
                            stagedFile.inputStream().use { input ->
                                input.copyTo(zos, bufferSize = 64 * 1024)
                            }
                            zos.closeEntry()
                        }
                        zos.finish()
                    }
                    runCatching { fos.fd.sync() }
                }
                EncryptedFileStore.atomicReplace(tempZip, destinationFile)
            } catch (e: Exception) {
                tempZip.delete()
                throw e
            }

            return BackupExportResult(destinationFile, manifest, destinationFile.length())
        } finally {
            derivedKey?.fill(0)
            stagingDir.deleteRecursively()
        }
    }

    @Throws(BackupValidationException::class, IOException::class)
    fun inspect(packageFile: File): BackupInspection {
        if (!packageFile.isFile || packageFile.length() == 0L) {
            throw BackupValidationException("Arquivo de backup indisponível ou vazio.")
        }

        var manifestBytes: ByteArray? = null
        val observedEntries = linkedMapOf<String, Pair<String, Long>>()

        try {
            ZipInputStream(FileInputStream(packageFile)).use { zis ->
                var entry = zis.nextEntry
                var entryCount = 0
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        throw BackupValidationException("Pacote de backup excede o limite de entradas permitidas.")
                    }
                    val name = validateZipEntryName(entry.name)
                    if (!entry.isDirectory) {
                        if (name == ENTRY_MANIFEST) {
                            if (manifestBytes != null) {
                                throw BackupValidationException("Manifesto duplicado no pacote de backup.")
                            }
                            manifestBytes = readBounded(zis, MAX_MANIFEST_BYTES, "Manifesto excede tamanho máximo.")
                        } else {
                            if (name in observedEntries) {
                                throw BackupValidationException("Entrada duplicada no pacote: $name")
                            }
                            val maxLimit = if (name == ENTRY_CATALOG_JSON || name == ENTRY_CATALOG_ENC) {
                                MAX_CATALOG_BYTES
                            } else {
                                MAX_MEDIA_ENTRY_BYTES
                            }
                            observedEntries[name] = digestAndCount(zis, maxLimit, name)
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: BackupValidationException) {
            throw e
        } catch (e: Exception) {
            throw BackupValidationException("Arquivo não é um pacote .bvbackup válido.", e)
        }

        val rawManifest = manifestBytes
            ?: throw BackupValidationException("Pacote inválido: manifest.json ausente.")
        val manifest = try {
            gson.fromJson(rawManifest.toString(Charsets.UTF_8), BackupManifest::class.java)
                ?: throw BackupValidationException("Manifesto de backup vazio.")
        } catch (e: BackupValidationException) {
            throw e
        } catch (e: Exception) {
            throw BackupValidationException("Manifesto de backup malformado.", e)
        }

        validateManifest(manifest, observedEntries)
        return BackupInspection(manifest, packageFile, packageFile.length())
    }

    @Throws(BackupValidationException::class, IOException::class)
    fun importFromFile(
        packageFile: File,
        mode: ImportMode,
        password: CharArray? = null,
        currentTermsRevision: String? = null
    ): BackupImportResult = importInternal(packageFile, mode, password, currentTermsRevision, null)

    @Throws(BackupValidationException::class, IOException::class)
    internal fun importInternal(
        packageFile: File,
        mode: ImportMode,
        password: CharArray? = null,
        currentTermsRevision: String? = null,
        onAfterCatalogCommit: (() -> Unit)? = null
    ): BackupImportResult {
        layout.ensureDirectories()
        val inspection = inspect(packageFile)
        val manifest = inspection.manifest

        var derivedKey: ByteArray? = null
        val stagingDir = File(layout.backupsDir, "import_staging_${UUID.randomUUID()}").apply { mkdirs() }
        val rollbackDir = File(layout.backupsDir, "rollback_${UUID.randomUUID()}").apply { mkdirs() }

        try {
            if (manifest.protected) {
                if (password == null || password.isEmpty()) {
                    throw BackupValidationException("Este backup é protegido por senha. Informe a senha para importar.")
                }
                val kdf = manifest.kdf ?: throw BackupValidationException("Parâmetros KDF ausentes no manifesto.")
                val salt = runCatching { Base64Compat.decode(kdf.saltBase64) }
                    .getOrElse { throw BackupValidationException("Salt inválido no manifesto.", it) }
                derivedKey = Pbkdf2Sha256.deriveKey(password, salt, kdf.iterations)
            }

            val catalogEntryName = if (manifest.protected) ENTRY_CATALOG_ENC else ENTRY_CATALOG_JSON
            var catalogEntryBytes: ByteArray? = null
            val stagedMediaDir = File(stagingDir, "media_files").apply { mkdirs() }
            val extractedMediaPaths = linkedSetOf<String>()

            ZipInputStream(FileInputStream(packageFile)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = validateZipEntryName(entry.name)
                    if (!entry.isDirectory) {
                        when {
                            name == catalogEntryName -> {
                                catalogEntryBytes = readBounded(zis, MAX_CATALOG_BYTES, "Catálogo excede o limite máximo.")
                            }
                            manifest.includesMedia && name.startsWith(MEDIA_PREFIX) -> {
                                val rawRel = name.removePrefix(MEDIA_PREFIX)
                                val relPath = if (manifest.protected) {
                                    if (!rawRel.endsWith(".enc")) {
                                        throw BackupValidationException("Entrada de mídia protegida inválida: $name")
                                    }
                                    rawRel.removeSuffix(".enc")
                                } else {
                                    rawRel
                                }
                                validateRelativeMediaPath(relPath)
                                val outFile = resolveSafeChild(stagedMediaDir, relPath)
                                outFile.parentFile?.mkdirs()
                                if (manifest.protected) {
                                    try {
                                        outFile.outputStream().use { out ->
                                            ChunkedAesGcmStream.decrypt(
                                                keyBytes = derivedKey!!,
                                                input = zis,
                                                output = out,
                                                aad = mediaAad(relPath)
                                            )
                                        }
                                    } catch (e: LocalCryptoException) {
                                        throw BackupValidationException("Senha incorreta ou mídia corrompida no backup.", e)
                                    }
                                } else {
                                    outFile.outputStream().use { out ->
                                        copyBounded(zis, out, MAX_MEDIA_ENTRY_BYTES, name)
                                    }
                                }
                                extractedMediaPaths += relPath
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val rawCatalog = catalogEntryBytes
                ?: throw BackupValidationException("Dados do catálogo ausentes no pacote de backup.")

            val decryptedCatalogJson = if (manifest.protected) {
                try {
                    SoftwareAesGcmCrypto(derivedKey!!)
                        .decrypt(rawCatalog, CATALOG_AAD.toByteArray(Charsets.UTF_8))
                        .toString(Charsets.UTF_8)
                } catch (e: LocalCryptoException) {
                    throw BackupValidationException("Senha incorreta ou pacote corrompido.", e)
                }
            } else {
                rawCatalog.toString(Charsets.UTF_8)
            }

            val payload = try {
                gson.fromJson(decryptedCatalogJson, CatalogBackupPayload::class.java)
                    ?: throw BackupValidationException("Conteúdo do catálogo vazio.")
            } catch (e: BackupValidationException) {
                throw e
            } catch (e: Exception) {
                throw BackupValidationException("JSON do catálogo inválido no backup.", e)
            }

            if (payload.schemaVersion !in 1..BackupManifest.CURRENT_SCHEMA_VERSION) {
                throw BackupValidationException("Versão de schema não suportada: ${payload.schemaVersion}.")
            }

            // Prepare encrypted sidecar metadata in staging for extracted media records
            val stagedRecordsToApply = mutableListOf<StagedMediaBundle>()
            if (manifest.includesMedia) {
                for (record in payload.savedMedia) {
                    validateRelativeMediaPath(record.relativeMediaPath)
                    if (record.relativeMediaPath !in extractedMediaPaths) continue
                    val mediaFile = resolveSafeChild(stagedMediaDir, record.relativeMediaPath)
                    val thumbRel = record.relativeThumbPath?.also(::validateRelativeMediaPath)
                    val thumbFile = thumbRel?.takeIf { it in extractedMediaPaths }
                        ?.let { resolveSafeChild(stagedMediaDir, it) }

                    val metaRel = buildMetadataRelativePath(record.relativeMediaPath, record.id)
                    val metaFile = resolveSafeChild(stagedMediaDir, metaRel)
                    writeEncryptedSidecarForRecord(metaFile, record)
                    stagedRecordsToApply += StagedMediaBundle(
                        mediaRelPath = record.relativeMediaPath,
                        stagedMedia = mediaFile,
                        thumbRelPath = thumbRel?.takeIf { thumbFile != null },
                        stagedThumb = thumbFile,
                        metaRelPath = metaRel,
                        stagedMeta = metaFile
                    )
                }
            }

            val existingSettings = settingsStore.load()
            val existingDiscoveries = loadDiscoveries()
            val existingHistory = loadRecognitionHistory()

            val finalDiscoveries = when (mode) {
                ImportMode.MERGE -> StorageMigrator.mergeDiscoveries(existingDiscoveries, payload.discoveries)
                ImportMode.REPLACE -> StorageMigrator.mergeDiscoveries(emptyList(), payload.discoveries)
            }

            val finalHistory = when (mode) {
                ImportMode.MERGE -> (existingHistory + payload.recognitionHistory)
                    .distinctBy { "${it.sourceType.orEmpty()}:${it.scientificName}" }
                    .take(MAX_HISTORY_ITEMS)
                ImportMode.REPLACE -> payload.recognitionHistory
                    .distinctBy { "${it.sourceType.orEmpty()}:${it.scientificName}" }
                    .take(MAX_HISTORY_ITEMS)
            }

            val finalSettings = computeFinalSettings(
                existing = existingSettings,
                incoming = payload.settings,
                mode = mode,
                currentTermsRevision = currentTermsRevision
            )

            // ---- Transactional Commit with Rollback ----
            val catalogRollbackDir = File(rollbackDir, "catalogo").apply { mkdirs() }
            val catalogTargets = listOf(
                layout.userSettingsFile,
                layout.discoveriesFile,
                layout.recognitionHistoryFile
            )
            val existedBefore = catalogTargets.associateWith { it.isFile }
            catalogTargets.forEach { target ->
                if (target.isFile) {
                    target.copyTo(File(catalogRollbackDir, target.name), overwrite = true)
                }
            }

            val addedMediaTargets = mutableListOf<File>()
            val filesRollbackBackup = File(rollbackDir, "files_backup")
            var replacedFilesDir = false
            var importedMediaCount = 0

            try {
                settingsStore.save(finalSettings)
                encryptedStore.writeText(
                    layout.discoveriesFile,
                    gson.toJson(finalDiscoveries),
                    StorageLayout.AAD_DISCOVERIES
                )
                encryptedStore.writeText(
                    layout.recognitionHistoryFile,
                    gson.toJson(finalHistory),
                    StorageLayout.AAD_RECOGNITION_HISTORY
                )

                onAfterCatalogCommit?.invoke()

                if (manifest.includesMedia) {
                    when (mode) {
                        ImportMode.MERGE -> {
                            for (bundle in stagedRecordsToApply) {
                                val targetMedia = resolveSafeChild(layout.filesDir, bundle.mediaRelPath)
                                if (targetMedia.isFile) continue // Never overwrite existing media in MERGE mode
                                targetMedia.parentFile?.mkdirs()
                                bundle.stagedMedia.copyTo(targetMedia, overwrite = false)
                                addedMediaTargets += targetMedia

                                if (bundle.thumbRelPath != null && bundle.stagedThumb != null) {
                                    val targetThumb = resolveSafeChild(layout.filesDir, bundle.thumbRelPath)
                                    targetThumb.parentFile?.mkdirs()
                                    bundle.stagedThumb.copyTo(targetThumb, overwrite = true)
                                    addedMediaTargets += targetThumb
                                }

                                val targetMeta = resolveSafeChild(layout.filesDir, bundle.metaRelPath)
                                targetMeta.parentFile?.mkdirs()
                                bundle.stagedMeta.copyTo(targetMeta, overwrite = true)
                                addedMediaTargets += targetMeta
                                importedMediaCount++
                            }
                        }
                        ImportMode.REPLACE -> {
                            // Backup existing media directory before replacing
                            if (layout.filesDir.isDirectory) {
                                copyDirectoryRecursively(layout.filesDir, filesRollbackBackup)
                                replacedFilesDir = true
                            }
                            layout.filesDir.deleteRecursively()
                            layout.filesDir.mkdirs()
                            for (bundle in stagedRecordsToApply) {
                                val targetMedia = resolveSafeChild(layout.filesDir, bundle.mediaRelPath)
                                targetMedia.parentFile?.mkdirs()
                                bundle.stagedMedia.copyTo(targetMedia, overwrite = true)

                                if (bundle.thumbRelPath != null && bundle.stagedThumb != null) {
                                    val targetThumb = resolveSafeChild(layout.filesDir, bundle.thumbRelPath)
                                    targetThumb.parentFile?.mkdirs()
                                    bundle.stagedThumb.copyTo(targetThumb, overwrite = true)
                                }

                                val targetMeta = resolveSafeChild(layout.filesDir, bundle.metaRelPath)
                                targetMeta.parentFile?.mkdirs()
                                bundle.stagedMeta.copyTo(targetMeta, overwrite = true)
                                importedMediaCount++
                            }
                        }
                    }
                }

                return BackupImportResult(
                    mode = mode,
                    discoveriesCount = finalDiscoveries.size,
                    recognitionHistoryCount = finalHistory.size,
                    importedMediaCount = importedMediaCount,
                    settingsRestored = true
                )
            } catch (commitError: Exception) {
                // Roll back catalog files
                catalogTargets.forEach { target ->
                    val backup = File(catalogRollbackDir, target.name)
                    if (existedBefore[target] == true && backup.isFile) {
                        runCatching { backup.copyTo(target, overwrite = true) }
                    } else {
                        runCatching { target.delete() }
                    }
                }
                // Roll back media changes
                if (replacedFilesDir && filesRollbackBackup.isDirectory) {
                    runCatching {
                        layout.filesDir.deleteRecursively()
                        copyDirectoryRecursively(filesRollbackBackup, layout.filesDir)
                    }
                } else {
                    addedMediaTargets.forEach { added -> runCatching { added.delete() } }
                }
                throw commitError
            }
        } finally {
            derivedKey?.fill(0)
            stagingDir.deleteRecursively()
            rollbackDir.deleteRecursively()
        }
    }

    private fun computeFinalSettings(
        existing: LocalSettingsData,
        incoming: BackupSettingsPayload,
        mode: ImportMode,
        currentTermsRevision: String?
    ): LocalSettingsData {
        val cleanIncomingName = incoming.name?.trim()?.replace(Regex("\\s+"), " ")
            ?.takeIf { it.isNotEmpty() && it.length <= 50 }
        val cleanIncomingLang = incoming.language.trim().lowercase().takeIf { it in SUPPORTED_LANGUAGES } ?: "pt"
        val keepCurrentTerms = currentTermsRevision != null &&
            existing.termsAccepted &&
            existing.termsRevision == currentTermsRevision

        return when (mode) {
            ImportMode.MERGE -> LocalSettingsData(
                name = existing.name ?: cleanIncomingName,
                storageKey = existing.storageKey,
                language = if (existing.name != null || existing.termsAccepted) existing.language else cleanIncomingLang,
                termsAccepted = existing.termsAccepted || incoming.termsAccepted,
                termsRevision = existing.termsRevision ?: incoming.termsRevision,
                termsAcceptedAtMillis = existing.termsAcceptedAtMillis ?: incoming.termsAcceptedAtMillis,
                airTutorialSeen = existing.airTutorialSeen || incoming.airTutorialSeen,
                notificationPermissionAsked = existing.notificationPermissionAsked
            )
            ImportMode.REPLACE -> LocalSettingsData(
                name = cleanIncomingName ?: existing.name,
                storageKey = existing.storageKey,
                language = cleanIncomingLang,
                termsAccepted = if (keepCurrentTerms) true else incoming.termsAccepted,
                termsRevision = if (keepCurrentTerms) existing.termsRevision else incoming.termsRevision,
                termsAcceptedAtMillis = if (keepCurrentTerms) existing.termsAcceptedAtMillis else incoming.termsAcceptedAtMillis,
                airTutorialSeen = incoming.airTutorialSeen,
                notificationPermissionAsked = existing.notificationPermissionAsked
            )
        }
    }

    private fun writeEncryptedSidecarForRecord(metaFile: File, record: BackupMediaRecord) {
        when (record.kind) {
            KIND_PHOTO -> {
                val json = gson.toJson(
                    mapOf(
                        "createdAt" to record.createdAt,
                        "recognitions" to record.photoRecognitions,
                        "locationName" to record.locationName,
                        "airCount" to record.airCount
                    )
                )
                encryptedStore.writeText(metaFile, json, StorageLayout.photoMetadataAad(record.id))
            }
            KIND_VIDEO -> {
                val json = gson.toJson(
                    mapOf(
                        "createdAt" to record.createdAt,
                        "recognitions" to record.photoRecognitions,
                        "locationName" to record.locationName,
                        "airCount" to record.airCount
                    )
                )
                encryptedStore.writeText(metaFile, json, StorageLayout.videoMetadataAad(record.id))
            }
            KIND_AUDIO -> {
                val json = gson.toJson(
                    mapOf(
                        "createdAt" to record.createdAt,
                        "recognitions" to record.audioRecognitions,
                        "locationName" to record.locationName
                    )
                )
                encryptedStore.writeText(metaFile, json, StorageLayout.audioMetadataAad(record.id))
            }
        }
    }

    private fun buildMetadataRelativePath(mediaRelPath: String, recordId: String): String {
        val parent = mediaRelPath.substringBeforeLast('/', "")
        val metaName = "$recordId.${StorageLayout.ENCRYPTED_METADATA_EXTENSION}"
        return if (parent.isEmpty()) metaName else "$parent/$metaName"
    }

    private fun validateManifest(
        manifest: BackupManifest,
        observedEntries: Map<String, Pair<String, Long>>
    ) {
        if (manifest.format != BackupManifest.FORMAT_ID) {
            throw BackupValidationException("Formato de backup não reconhecido: ${manifest.format}.")
        }
        if (manifest.formatVersion != BackupManifest.CURRENT_FORMAT_VERSION) {
            throw BackupValidationException("Versão do pacote .bvbackup não suportada: ${manifest.formatVersion}.")
        }
        if (manifest.schemaVersion !in 1..BackupManifest.CURRENT_SCHEMA_VERSION) {
            throw BackupValidationException("Versão de schema do catálogo não suportada: ${manifest.schemaVersion}.")
        }
        if (manifest.protected) {
            val kdf = manifest.kdf
                ?: throw BackupValidationException("Backup protegido sem metadados de derivação de chave (KDF).")
            if (kdf.algorithm != Pbkdf2Sha256.ALGORITHM_NAME) {
                throw BackupValidationException("Algoritmo KDF não suportado: ${kdf.algorithm}.")
            }
            if (kdf.iterations !in 1..MAX_ALLOWED_KDF_ITERATIONS) {
                throw BackupValidationException("Número de iterações KDF fora do intervalo seguro.")
            }
            if (manifest.cipher != BackupManifest.CIPHER_AES_256_GCM) {
                throw BackupValidationException("Cifra não suportada: ${manifest.cipher}.")
            }
        }

        val expectedCatalog = if (manifest.protected) ENTRY_CATALOG_ENC else ENTRY_CATALOG_JSON
        val declaredByPath = manifest.entries.associateBy { it.path }
        if (declaredByPath.size != manifest.entries.size) {
            throw BackupValidationException("Manifesto contém entradas duplicadas.")
        }
        if (expectedCatalog !in declaredByPath) {
            throw BackupValidationException("Manifesto não declara a entrada principal do catálogo ($expectedCatalog).")
        }
        if (observedEntries.keys != declaredByPath.keys) {
            throw BackupValidationException("O conteúdo do pacote não corresponde às entradas declaradas no manifesto.")
        }

        for ((path, expected) in declaredByPath) {
            val (actualSha256, actualSize) = observedEntries.getValue(path)
            if (actualSize != expected.sizeBytes || !actualSha256.equals(expected.sha256, ignoreCase = true)) {
                throw BackupValidationException("Falha na verificação de integridade SHA-256 para: $path")
            }
        }
    }

    private fun validateZipEntryName(rawName: String): String {
        if (rawName.isBlank() || rawName.startsWith("/") || rawName.startsWith("\\") || rawName.contains("\\")) {
            throw BackupValidationException("Entrada insegura detectada no arquivo ZIP: $rawName")
        }
        val segments = rawName.split("/")
        if (segments.any { it == ".." || it == "." || it.contains(":") }) {
            throw BackupValidationException("Tentativa de path traversal (Zip Slip) bloqueada: $rawName")
        }
        return rawName
    }

    private fun validateRelativeMediaPath(relPath: String) {
        validateZipEntryName(relPath)
        val allowedPrefixes = listOf(
            "${StorageLayout.PHOTO_RECORDS_DIR}/",
            "${StorageLayout.VIDEO_RECORDS_DIR}/",
            "${StorageLayout.AUDIO_RECORDS_DIR}/"
        )
        if (allowedPrefixes.none { relPath.startsWith(it) }) {
            throw BackupValidationException("Caminho de mídia fora das pastas permitidas: $relPath")
        }
    }

    private fun resolveSafeChild(baseDir: File, relativePath: String): File {
        val canonicalBase = baseDir.canonicalFile
        val resolved = File(canonicalBase, relativePath).canonicalFile
        val basePrefix = canonicalBase.path + File.separator
        if (resolved.path != canonicalBase.path && !resolved.path.startsWith(basePrefix)) {
            throw BackupValidationException("Caminho inválido fora do diretório base: $relativePath")
        }
        return resolved
    }

    private fun loadDiscoveries(): List<UserSpeciesDiscovery> = runCatching {
        val text = encryptedStore.readText(layout.discoveriesFile, StorageLayout.AAD_DISCOVERIES, allowLegacyPlaintext = false)
            ?: return emptyList()
        gson.fromJson<List<UserSpeciesDiscovery>>(
            text,
            object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
        ).orEmpty()
    }.getOrDefault(emptyList())

    private fun loadRecognitionHistory(): List<BirdNetRecognition> = runCatching {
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

    private fun readBounded(input: InputStream, maxBytes: Long, errorMessage: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) throw BackupValidationException(errorMessage)
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun copyBounded(input: InputStream, output: java.io.OutputStream, maxBytes: Long, entryName: String) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw BackupValidationException("Entrada excede tamanho máximo permitido: $entryName")
            }
            output.write(buffer, 0, read)
        }
    }

    private fun digestAndCount(input: InputStream, maxBytes: Long, entryName: String): Pair<String, Long> {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) {
                throw BackupValidationException("Entrada excede tamanho máximo permitido: $entryName")
            }
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) } to total
    }

    private fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyDirectoryRecursively(sourceDir: File, targetDir: File) {
        targetDir.mkdirs()
        sourceDir.walkTopDown().forEach { file ->
            val rel = file.relativeTo(sourceDir).path
            if (rel.isEmpty()) return@forEach
            val dest = File(targetDir, rel)
            if (file.isDirectory) {
                dest.mkdirs()
            } else {
                dest.parentFile?.mkdirs()
                file.copyTo(dest, overwrite = true)
            }
        }
    }

    private fun mediaAad(relativePath: String): ByteArray =
        "backup:media/$relativePath".toByteArray(Charsets.UTF_8)

    private data class StagedMediaBundle(
        val mediaRelPath: String,
        val stagedMedia: File,
        val thumbRelPath: String?,
        val stagedThumb: File?,
        val metaRelPath: String,
        val stagedMeta: File
    )

    companion object {
        const val FILE_EXTENSION = "bvbackup"
        private const val ENTRY_MANIFEST = "manifest.json"
        private const val ENTRY_CATALOG_JSON = "catalog.json"
        private const val ENTRY_CATALOG_ENC = "catalog.enc"
        private const val MEDIA_PREFIX = "media/"
        private const val CATALOG_AAD = "backup:catalog"

        private const val KIND_PHOTO = "photo"
        private const val KIND_VIDEO = "video"
        private const val KIND_AUDIO = "audio"

        private const val MAX_HISTORY_ITEMS = 10
        private const val MAX_ZIP_ENTRIES = 10_000
        private const val MAX_MANIFEST_BYTES = 256L * 1024L
        private const val MAX_CATALOG_BYTES = 20L * 1024L * 1024L
        private const val MAX_MEDIA_ENTRY_BYTES = 512L * 1024L * 1024L
        private const val MAX_ALLOWED_KDF_ITERATIONS = 2_000_000
        private const val MIN_FREE_SPACE_BUFFER_BYTES = 2L * 1024L * 1024L
        private val SUPPORTED_LANGUAGES = setOf("pt", "en", "es")
    }
}
