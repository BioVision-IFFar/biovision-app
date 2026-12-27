package br.edu.iffar.biovision.ui.recognition

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.image.ImageSpeciesRecognizer
import br.edu.iffar.biovision.data.local.photo.PhotoRecognition
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.data.local.video.SavedVideoRepository
import br.edu.iffar.biovision.data.local.video.VideoSpeciesRecognizer
import br.edu.iffar.biovision.util.LocationHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import java.io.File
import kotlin.math.roundToInt

data class RecognizedSpeciesItem(
    val scientificName: String,
    val commonNames: String,
    val speciesImageUrl: String?,
    val confidence: Float,
    val inferenceMillis: Long = 0L
) {
    val displayName: String
        get() = commonNames.substringBefore(',').trim().ifBlank { scientificName }

    val isLowConfidence: Boolean
        get() = confidence < LOW_CONFIDENCE_THRESHOLD

    private companion object {
        const val LOW_CONFIDENCE_THRESHOLD = 0.40f
    }
}

sealed interface FastImageRecognitionState {
    object Idle : FastImageRecognitionState

    data class Loading(
        val mediaFile: File,
        val isVideo: Boolean = false
    ) : FastImageRecognitionState {
        val photoFile: File get() = mediaFile
    }

    data class Result(
        val mediaFile: File,
        val isVideo: Boolean = false,
        val speciesList: List<RecognizedSpeciesItem>,
        val isSaved: Boolean = false,
        val isSaving: Boolean = false,
        val saveError: String? = null
    ) : FastImageRecognitionState {
        val photoFile: File get() = mediaFile
        val scientificName: String get() = speciesList.firstOrNull()?.scientificName.orEmpty()
        val commonNames: String get() = speciesList.firstOrNull()?.commonNames.orEmpty()
        val speciesImageUrl: String? get() = speciesList.firstOrNull()?.speciesImageUrl
        val confidence: Float get() = speciesList.firstOrNull()?.confidence ?: 0f
        val inferenceMillis: Long get() = speciesList.firstOrNull()?.inferenceMillis ?: 0L
        val displayName: String get() = speciesList.firstOrNull()?.displayName.orEmpty()
        val isLowConfidence: Boolean get() = speciesList.firstOrNull()?.isLowConfidence ?: false
    }

    data class Error(
        val mediaFile: File,
        val isVideo: Boolean = false,
        val message: String
    ) : FastImageRecognitionState {
        val photoFile: File get() = mediaFile
    }
}

class ImageRecognitionViewModel(application: Application) : AndroidViewModel(application) {
    private val bioVisionApplication = application as BioVisionApplication
    private val imageRecognizer = ImageSpeciesRecognizer(application.applicationContext)

    private val _state = MutableStateFlow<FastImageRecognitionState>(FastImageRecognitionState.Idle)
    val state: StateFlow<FastImageRecognitionState> = _state.asStateFlow()

    private var recognitionLocationName: String? = null
    private var analysisJob: Job? = null

    fun recognize(mediaFile: File, isVideo: Boolean = false) {
        recognize(mediaFile, recognitionLocationName, isVideo)
    }

    fun recognize(mediaFile: File, locationName: String?, isVideo: Boolean = false) {
        if (_state.value is FastImageRecognitionState.Loading) return
        backgroundObserver?.cancel()
        backgroundEntryId = null
        recognitionLocationName = locationName
        _state.value = FastImageRecognitionState.Loading(mediaFile = mediaFile, isVideo = isVideo)

        val previous = analysisJob
        previous?.cancel()
        analysisJob = viewModelScope.launch {
            // Wait for native inference to finish before reusing its model session.
            previous?.cancelAndJoin()
            if (isVideo) {
                processVideoRecognition(mediaFile)
            } else {
                processImageRecognition(mediaFile)
            }
        }
    }

    private suspend fun processImageRecognition(photoFile: File) {
        if (!imageRecognizer.isModelInstalled()) {
            _state.value = FastImageRecognitionState.Error(
                mediaFile = photoFile,
                isVideo = false,
                message = "O modelo de IA de imagens ainda não foi baixado. Toque em 'Abaixar' na seção IA's da tela inicial."
            )
            return
        }

        try {
            val prediction = withContext(Dispatchers.Default) {
                imageRecognizer.recognize(photoFile)
            }
            if (prediction.confidence < MINIMUM_RECOGNITION_CONFIDENCE) {
                _state.value = FastImageRecognitionState.Error(
                    mediaFile = photoFile,
                    isVideo = false,
                    message = "Não foi possível reconhecer um animal nesta foto."
                )
                return
            }
            val localSpecies = withContext(Dispatchers.IO) {
                bioVisionApplication.speciesRepository.findByScientificName(prediction.scientificName)
            }
            val item = RecognizedSpeciesItem(
                scientificName = localSpecies?.scientificName ?: prediction.scientificName,
                commonNames = localSpecies?.nomes.orEmpty(),
                speciesImageUrl = localSpecies?.imagem,
                confidence = prediction.confidence,
                inferenceMillis = prediction.inferenceMillis
            )
            _state.value = FastImageRecognitionState.Result(
                mediaFile = photoFile,
                isVideo = false,
                speciesList = listOf(item)
            )
            bioVisionApplication.recognitionHistoryRepository.addRecognitions(
                listOf(
                    BirdNetRecognition(
                        scientificName = item.scientificName,
                        commonNames = item.commonNames,
                        confidence = (item.confidence * 100).roundToInt(),
                        imageUrl = item.speciesImageUrl,
                        sourceType = "image"
                    )
                )
            )
            bioVisionApplication.userDiscoveryRepository.markDiscovered(
                scientificName = item.scientificName,
                commonName = item.displayName,
                sourceType = "image",
                modelName = "biovision_species_v1",
                occurredAtMillis = System.currentTimeMillis(),
                locationName = recognitionLocationName
            )
        } catch (exception: Exception) {
            if (exception is kotlinx.coroutines.CancellationException) throw exception
            _state.value = FastImageRecognitionState.Error(
                mediaFile = photoFile,
                isVideo = false,
                message = exception.message?.takeIf { it.isNotBlank() } ?: "Não foi possível reconhecer esta foto agora."
            )
        }
    }

    private suspend fun processVideoRecognition(videoFile: File) {
        try {
            val id = br.edu.iffar.biovision.data.local.notifications.BackgroundTasks.enqueueVideo(
                getApplication(), videoFile, recognitionLocationName)
            val current = _state.value as? FastImageRecognitionState.Loading
            if (current?.isVideo == true && current.mediaFile == videoFile) openBackgroundResult(id)
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.value = FastImageRecognitionState.Error(videoFile, true, e.message ?: "Nao foi possivel iniciar a analise.")
        }
    }

    private var backgroundEntryId: String? = null
    private var backgroundObserver: kotlinx.coroutines.Job? = null

    fun openBackgroundResult(id: String) {
        backgroundObserver?.cancel()
        backgroundEntryId = id
        backgroundObserver = viewModelScope.launch {
            bioVisionApplication.notificationHistory.entries.map { entries -> entries.find { it.id == id } }
                .distinctUntilChanged().collect { item ->
                if (item == null) {
                    _state.value = FastImageRecognitionState.Idle
                    return@collect
                }
                recognitionLocationName = item.locationName
                val file = File(item.mediaPath.orEmpty())
                _state.value = when {
                    item.active -> FastImageRecognitionState.Loading(file, true)
                    item.status == "ready" && item.species.isNotEmpty() ->
                        FastImageRecognitionState.Result(file, true, item.species, isSaved = item.saved)
                    else -> FastImageRecognitionState.Error(file, true, item.message)
                }
            }
        }
    }

    fun saveResult(locationName: String?) {
        val current = _state.value as? FastImageRecognitionState.Result ?: return
        val savedEntryId = backgroundEntryId
        if (current.isSaved || current.isSaving) return
        _state.value = current.copy(isSaving = true, saveError = null)

        viewModelScope.launch {
            try {
                val savedLocation = locationName
                    ?.takeUnless { it.startsWith("LOCALIZAÇÃO", ignoreCase = true) }
                    ?: recognitionLocationName
                    ?: LocationHelper(getApplication<Application>()).getCurrentLocationDetails(fresh = true)?.toFullString()

                val recognitions = current.speciesList.map { item ->
                    PhotoRecognition(
                        scientificName = item.scientificName,
                        commonName = item.displayName,
                        confidence = (item.confidence * 100).roundToInt(),
                        imageUrl = item.speciesImageUrl
                    )
                }

                val app = getApplication<Application>()
                val targetDir = BioVisionStorage.filesDir(app)
                val crypto = BioVisionStorage.crypto(app)

                val savedFile = withContext(Dispatchers.IO) {
                    if (current.isVideo) {
                        val record = SavedVideoRepository(targetDir, crypto).save(
                            source = current.mediaFile,
                            recognitions = recognitions,
                            locationName = savedLocation
                        )
                        record.file
                    } else {
                        val record = SavedPhotoRepository(targetDir, crypto).save(
                            source = current.mediaFile,
                            recognitions = recognitions,
                            locationName = savedLocation
                        )
                        record.file
                    }
                }

                _state.value = current.copy(
                    mediaFile = savedFile,
                    isSaved = true,
                    isSaving = false,
                    saveError = null
                )
                savedEntryId?.let { id ->
                    bioVisionApplication.notificationHistory.update(id) {
                        it.copy(saved = true, mediaPath = savedFile.absolutePath)
                    }
                }
                bioVisionApplication.todaySpeciesRepository.refresh()
            } catch (exception: Exception) {
                _state.value = current.copy(
                    isSaving = false,
                    saveError = if (current.isVideo) "Não foi possível salvar o vídeo." else "Não foi possível salvar a foto."
                )
            }
        }
    }

    fun dismiss() {
        analysisJob?.cancel()
        backgroundObserver?.cancel()
        backgroundEntryId = null
        _state.value = FastImageRecognitionState.Idle
    }

    private companion object {
        const val MINIMUM_RECOGNITION_CONFIDENCE = 0.20f
    }
}
