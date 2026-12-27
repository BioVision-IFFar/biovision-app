package br.edu.iffar.biovision.ui.audio

import android.app.Application
import android.media.MediaPlayer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.audio.SavedAudioRecord
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.BioVisionApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AudioDetailViewModel(application: Application) : AndroidViewModel(application) {
    private fun repository() = SavedAudioRepository(
        BioVisionStorage.filesDir(getApplication()),
        BioVisionStorage.crypto(getApplication())
    )
    private var player: MediaPlayer? = null
    private var preparing = false
    private var progressJob: Job? = null
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying = _isPlaying.asStateFlow()
    private val _positionSeconds = MutableStateFlow(0)
    val positionSeconds = _positionSeconds.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _audioInfo = MutableStateFlow<SavedAudioUiModel?>(null)
    val audioInfo: StateFlow<SavedAudioUiModel?> = _audioInfo.asStateFlow()

    private val _identifications = MutableStateFlow<List<AudioIdentificationUiModel>>(emptyList())
    val identifications: StateFlow<List<AudioIdentificationUiModel>> = _identifications.asStateFlow()

    fun loadAudioDetails(audioId: String) {
        stopPlayback()
        viewModelScope.launch {
            val record = withContext(Dispatchers.IO) { repository().find(audioId) }
            _audioInfo.value = record?.toDetailUiModel()
            _identifications.value = record?.recognitions.orEmpty().map {
                AudioIdentificationUiModel(it.scientificName, it.displayName, it.scientificName, it.confidence, it.imageUrl)
            }
            _error.value = if (record == null) "Áudio não encontrado neste dispositivo." else null
        }
    }

    fun togglePlayback() {
        if (preparing) return
        val path = _audioInfo.value?.audioFilePath ?: return
        if (_isPlaying.value) {
            player?.pause()
            _isPlaying.value = false
            progressJob?.cancel()
            return
        }
        _error.value = null
        val existing = player
        if (existing != null) {
            runCatching { existing.start(); trackProgress() }.onFailure { playbackFailed() }
            return
        }
        runCatching {
            val created = MediaPlayer()
            player = created
            preparing = true
            created.setDataSource(path)
            created.setOnPreparedListener {
                preparing = false
                it.start()
                trackProgress()
            }
            created.setOnCompletionListener { stopPlayback() }
            created.setOnErrorListener { _, _, _ -> playbackFailed(); true }
            created.prepareAsync()
        }.onFailure { playbackFailed() }
    }

    private fun trackProgress() {
        _isPlaying.value = true
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (_isPlaying.value) {
                _positionSeconds.value = (player?.currentPosition ?: 0) / 1000
                delay(250)
            }
        }
    }

    private fun playbackFailed() {
        stopPlayback()
        _error.value = "Não foi possível reproduzir este áudio."
    }

    fun stopPlayback() {
        progressJob?.cancel()
        player?.release()
        player = null
        preparing = false
        _isPlaying.value = false
        _positionSeconds.value = 0
    }

    fun deleteAudio(onSuccess: () -> Unit) {
        val id = _audioInfo.value?.id ?: return
        stopPlayback()
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) { repository().delete(id) }
            if (deleted) {
                (getApplication<android.app.Application>() as BioVisionApplication)
                    .todaySpeciesRepository
                    .refresh()
                withContext(Dispatchers.Main) {
                    onSuccess()
                }
            } else {
                _error.value = "Não foi possível excluir o áudio."
            }
        }
    }

    override fun onCleared() {
        stopPlayback()
        super.onCleared()
    }

    private fun SavedAudioRecord.toDetailUiModel(): SavedAudioUiModel {
        val locale = java.util.Locale.forLanguageTag("pt-BR")
        val date = java.util.Date(createdAt)
        return SavedAudioUiModel(
            id = id,
            dateLabel = java.text.SimpleDateFormat("MMM d", locale).format(date),
            fullLocation = locationName?.takeIf { it.isNotBlank() } ?: "Localização não registrada",
            time = java.text.SimpleDateFormat("HH:mm", locale).format(date),
            birdsCount = recognitions.size,
            audioFilePath = file.absolutePath,
            createdAt = createdAt,
            searchText = recognitions.joinToString(" ") { "${it.commonNames} ${it.scientificName}" }
        )
    }
}
