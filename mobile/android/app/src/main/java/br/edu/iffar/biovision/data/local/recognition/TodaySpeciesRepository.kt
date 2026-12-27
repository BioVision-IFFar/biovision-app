package br.edu.iffar.biovision.data.local.recognition

import android.content.Context
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.AccountStorage
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TodaySpeciesEntry(
    val scientificName: String,
    val displayName: String,
    val registrations: Int,
    val registrationsByPeriod: List<Int>
)

data class TodaySpeciesStatistics(
    val totalSavedSpecies: Int = 0,
    val registrationsLast24Hours: Int = 0,
    val species: List<TodaySpeciesEntry> = emptyList(),
    val periodLabels: List<String> = emptyList()
)

data class FoundSpecies(
    val id: String,
    val scientificName: String,
    val commonName: String,
    val imageUrl: String?,
    val localPhotoFile: File?,
    val locationName: String?,
    val createdAt: Long,
    val sourceType: String
)

/**
 * Builds the found species list and statistics from records deliberately saved or discovered on this device.
 */
class TodaySpeciesRepository(private val context: Context) {
    private val gson = Gson()
    private val _statistics = MutableStateFlow(TodaySpeciesStatistics())
    val statistics: StateFlow<TodaySpeciesStatistics> = _statistics.asStateFlow()

    private val _foundSpecies = MutableStateFlow<List<FoundSpecies>>(emptyList())
    val foundSpecies: StateFlow<List<FoundSpecies>> = _foundSpecies.asStateFlow()

    private val _totalFoundCount = MutableStateFlow(0)
    val totalFoundCount: StateFlow<Int> = _totalFoundCount.asStateFlow()

    suspend fun refresh(now: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) {
            runCatching {
                val stats = buildStatistics(now)
                val found = buildFoundSpecies()
                _statistics.value = stats
                _foundSpecies.value = found
                val app = context.applicationContext as? BioVisionApplication
                val liveDiscoveriesCount = app?.userDiscoveryRepository?.discoveries?.value?.size ?: 0
                _totalFoundCount.value = maxOf(stats.totalSavedSpecies, found.size, liveDiscoveriesCount)
            }.onFailure { error ->
                error.printStackTrace()
            }
        }
    }

    private fun candidateStorageDirs(): Set<File> {
        val dirs = linkedSetOf<File>()
        runCatching { dirs.add(AccountStorage.filesDir(context)) }
        runCatching { dirs.add(context.applicationContext.filesDir) }
        runCatching {
            val accountsRoot = File(context.applicationContext.filesDir, "accounts")
            if (accountsRoot.isDirectory) {
                accountsRoot.listFiles()?.filter { it.isDirectory }?.let { dirs.addAll(it) }
            }
        }
        return dirs
    }

    private fun buildStatistics(now: Long): TodaySpeciesStatistics {
        val events = buildList {
            for (dir in candidateStorageDirs()) {
                SavedPhotoRepository(dir).all().forEach { record ->
                    record.recognitions.forEach { recognition ->
                        add(Registration(record.createdAt, recognition.scientificName, recognition.commonName))
                    }
                }
                br.edu.iffar.biovision.data.local.video.SavedVideoRepository(dir).all().forEach { record ->
                    record.recognitions.forEach { recognition ->
                        add(Registration(record.createdAt, recognition.scientificName, recognition.commonName))
                    }
                }
                SavedAudioRepository(dir).all().forEach { record ->
                    record.recognitions.forEach { recognition ->
                        add(Registration(record.createdAt, recognition.scientificName, recognition.displayName))
                    }
                }
            }
        }.filter { it.scientificName.isNotBlank() }

        val windowStart = now - DAY_MILLIS
        val recentEvents = events.filter { it.createdAt in windowStart..now }
        val labels = List(PERIOD_COUNT) { index ->
            val time = windowStart + index * PERIOD_MILLIS
            SimpleDateFormat("HH'h'", Locale("pt", "BR")).format(Date(time))
        }

        val rankedSpecies = recentEvents
            .groupBy { it.scientificName.normalized() }
            .values
            .map { speciesEvents ->
                val example = speciesEvents.first()
                TodaySpeciesEntry(
                    scientificName = example.scientificName,
                    displayName = example.displayName.ifBlank { example.scientificName },
                    registrations = speciesEvents.size,
                    registrationsByPeriod = List(PERIOD_COUNT) { period ->
                        val periodStart = windowStart + period * PERIOD_MILLIS
                        val periodEnd = periodStart + PERIOD_MILLIS
                        speciesEvents.count { it.createdAt in periodStart until periodEnd }
                    }
                )
            }
            .sortedWith(
                compareByDescending<TodaySpeciesEntry> { it.registrations }
                    .thenBy { it.displayName.lowercase(Locale.getDefault()) }
            )
            .take(MAX_VISIBLE_SPECIES)

        return TodaySpeciesStatistics(
            totalSavedSpecies = events.map { it.scientificName.normalized() }.distinct().size,
            registrationsLast24Hours = recentEvents.size,
            species = rankedSpecies,
            periodLabels = labels
        )
    }

    private suspend fun buildFoundSpecies(): List<FoundSpecies> {
        val app = context.applicationContext as? BioVisionApplication
        val speciesDao = app?.speciesRepository
        val rawList = mutableListOf<FoundSpecies>()
        val candidateDirs = candidateStorageDirs()

        // 1. Saved Photos from all candidate directories
        for (dir in candidateDirs) {
            SavedPhotoRepository(dir).all().forEach { record ->
                record.recognitions.forEach { rec ->
                    if (rec.scientificName.isNotBlank()) {
                        rawList.add(
                            FoundSpecies(
                                id = "photo_${record.id}_${rec.scientificName}",
                                scientificName = rec.scientificName,
                                commonName = rec.commonName.ifBlank { rec.scientificName },
                                imageUrl = rec.imageUrl,
                                localPhotoFile = record.file.takeIf { it.isFile && it.length() > 0 },
                                locationName = record.locationName,
                                createdAt = record.createdAt,
                                sourceType = "image"
                            )
                        )
                    }
                }
            }
        }

        // 2. Saved Audios from all candidate directories
        for (dir in candidateDirs) {
            SavedAudioRepository(dir).all().forEach { record ->
                record.recognitions.forEach { rec ->
                    if (rec.scientificName.isNotBlank()) {
                        rawList.add(
                            FoundSpecies(
                                id = "audio_${record.id}_${rec.scientificName}",
                                scientificName = rec.scientificName,
                                commonName = rec.displayName.ifBlank { rec.scientificName },
                                imageUrl = rec.imageUrl,
                                localPhotoFile = null,
                                locationName = record.locationName,
                                createdAt = record.createdAt,
                                sourceType = "audio"
                            )
                        )
                    }
                }
            }
        }

        // 3. Saved Videos from all candidate directories
        for (dir in candidateDirs) {
            br.edu.iffar.biovision.data.local.video.SavedVideoRepository(dir).all().forEach { record ->
                record.recognitions.forEach { rec ->
                    if (rec.scientificName.isNotBlank()) {
                        rawList.add(
                            FoundSpecies(
                                id = "video_${record.id}_${rec.scientificName}",
                                scientificName = rec.scientificName,
                                commonName = rec.commonName.ifBlank { rec.scientificName },
                                imageUrl = rec.imageUrl,
                                localPhotoFile = (record.thumbnailFile ?: record.file).takeIf { it.isFile && it.length() > 0 },
                                locationName = record.locationName,
                                createdAt = record.createdAt,
                                sourceType = "video"
                            )
                        )
                    }
                }
            }
        }

        // 3. User Discoveries from disk
        for (dir in candidateDirs) {
            val discoveriesFile = File(dir, "user_species_discoveries.json")
            if (discoveriesFile.isFile) {
                runCatching {
                    val type = object : TypeToken<List<UserSpeciesDiscovery>>() {}.type
                    val discoveries = gson.fromJson<List<UserSpeciesDiscovery>>(discoveriesFile.readText(), type).orEmpty()
                    discoveries.forEach { disc ->
                        if (disc.scientificName.isNotBlank()) {
                            rawList.add(
                                FoundSpecies(
                                    id = "discovery_${disc.scientificName}",
                                    scientificName = disc.scientificName,
                                    commonName = disc.commonName.ifBlank { disc.scientificName },
                                    imageUrl = null,
                                    localPhotoFile = null,
                                    locationName = disc.locationName,
                                    createdAt = disc.firstObservedAtMillis,
                                    sourceType = disc.sources.lastOrNull()?.sourceType ?: "discovery"
                                )
                            )
                        }
                    }
                }
            }
        }

        // 4. Live User Discoveries from memory
        app?.userDiscoveryRepository?.discoveries?.value?.forEach { disc ->
            if (disc.scientificName.isNotBlank()) {
                rawList.add(
                    FoundSpecies(
                        id = "live_disc_${disc.scientificName}",
                        scientificName = disc.scientificName,
                        commonName = disc.commonName.ifBlank { disc.scientificName },
                        imageUrl = null,
                        localPhotoFile = null,
                        locationName = disc.locationName,
                        createdAt = disc.firstObservedAtMillis,
                        sourceType = disc.sources.lastOrNull()?.sourceType ?: "discovery"
                    )
                )
            }
        }

        // 5. Recognition history from disk
        for (dir in candidateDirs) {
            val historyFile = File(dir, "recognition_history.json")
            if (historyFile.isFile) {
                runCatching {
                    val type = object : TypeToken<List<BirdNetRecognition>>() {}.type
                    val history = gson.fromJson<List<BirdNetRecognition>>(historyFile.readText(), type).orEmpty()
                    history.forEachIndexed { index, rec ->
                        if (rec.scientificName.isNotBlank()) {
                            rawList.add(
                                FoundSpecies(
                                    id = "history_${rec.scientificName}_$index",
                                    scientificName = rec.scientificName,
                                    commonName = rec.displayName.ifBlank { rec.scientificName },
                                    imageUrl = rec.imageUrl,
                                    localPhotoFile = null,
                                    locationName = null,
                                    createdAt = System.currentTimeMillis() - (index * 60_000L),
                                    sourceType = rec.sourceType ?: "history"
                                )
                            )
                        }
                    }
                }
            }
        }

        // 6. Group by normalized scientific name and resolve catalog details
        val grouped = rawList.groupBy { it.scientificName.normalized() }

        val resolvedList = grouped.values.map { itemsForSpecies ->
            val latest = itemsForSpecies.maxByOrNull { it.createdAt } ?: itemsForSpecies.first()
            val photoFile = itemsForSpecies.firstOrNull { it.localPhotoFile?.isFile == true && it.localPhotoFile.length() > 0 }?.localPhotoFile
            val bestLocation = itemsForSpecies.firstOrNull { !it.locationName.isNullOrBlank() }?.locationName
            val existingImage = itemsForSpecies.firstOrNull { !it.imageUrl.isNullOrBlank() }?.imageUrl
            val bestCommonName = itemsForSpecies.firstOrNull { it.commonName.isNotBlank() && !it.commonName.equals(it.scientificName, ignoreCase = true) }?.commonName
                ?: latest.commonName

            val dbSpecies = runCatching { speciesDao?.findByScientificName(latest.scientificName) }.getOrNull()

            val finalScientificName = dbSpecies?.scientificName ?: latest.scientificName
            val finalCommonName = if ((bestCommonName.isBlank() || bestCommonName.equals(finalScientificName, ignoreCase = true)) && dbSpecies != null && dbSpecies.nomes.isNotBlank()) {
                dbSpecies.nomes.substringBefore(',').trim()
            } else {
                bestCommonName.ifBlank { finalScientificName }
            }
            val finalImageUrl = existingImage ?: dbSpecies?.imagem

            FoundSpecies(
                id = "species_${finalScientificName.normalized()}",
                scientificName = finalScientificName,
                commonName = finalCommonName,
                imageUrl = finalImageUrl,
                localPhotoFile = photoFile,
                locationName = bestLocation,
                createdAt = latest.createdAt,
                sourceType = latest.sourceType
            )
        }

        return resolvedList.sortedByDescending { it.createdAt }
    }

    private data class Registration(
        val createdAt: Long,
        val scientificName: String,
        val displayName: String
    )

    private fun String.normalized(): String = trim().lowercase(Locale.ROOT).replace(Regex("[\\s_]+"), " ")

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
        const val PERIOD_COUNT = 8
        const val PERIOD_MILLIS = DAY_MILLIS / PERIOD_COUNT
        const val MAX_VISIBLE_SPECIES = 4
    }
}
