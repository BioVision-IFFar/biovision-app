package br.edu.iffar.biovision.ui.air

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.air.*
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.data.local.video.SavedVideoRepository
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.notifications.BackgroundTasks
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import java.io.File

sealed interface AirState {
    data object Idle : AirState
    data class Loading(val progress: Float, val message: String, val mediaFile: File, val isVideo: Boolean) : AirState
    data class Result(val analysis: AirAnalysis, val busy: Boolean = false, val saved: Boolean = false,
                      val message: String? = null) : AirState
    data class Error(val message: String) : AirState
}

class AirViewModel(application: Application) : AndroidViewModel(application) {
    private val mutableState = MutableStateFlow<AirState>(AirState.Idle)
    val state = mutableState.asStateFlow()
    private var task: Job? = null
    private var generation = 0
    private var observer: Job? = null
    private var entryId: String? = null
    private val history get() = getApplication<BioVisionApplication>().notificationHistory

    fun analyze(source: File, isVideo: Boolean, category: AirCategory, locationName: String? = null) {
        if ((mutableState.value as? AirState.Result)?.busy == true) return
        dismiss()
        val token = generation
        mutableState.value = AirState.Loading(0f, "Preparando contagem…", source, isVideo)
        task = viewModelScope.launch {
            try {
                val id = BackgroundTasks.enqueueAir(getApplication(), source, isVideo, category, locationName)
                if (token == generation) openBackgroundResult(id)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (token == generation) mutableState.value = AirState.Error(error.message ?: "Não foi possível analisar esta mídia.")
            }
        }
    }

    fun openBackgroundResult(id: String) {
        observer?.cancel()
        entryId = id
        observer = viewModelScope.launch {
            history.entries.map { entries -> entries.find { it.id == id } }.distinctUntilChanged().collect { item ->
                mutableState.value = when {
                    item == null -> AirState.Idle
                    item.kind != "air" -> AirState.Error("Esta tarefa não é uma contagem AIR.")
                    item.active -> AirState.Loading(item.progress.coerceAtLeast(0) / 100f, item.message,
                        File(item.mediaPath.orEmpty()), item.airIsVideo)
                    item.status == "ready" -> runCatching {
                        AirState.Result(item.airResult?.analysis() ?: error("Resultado indisponível."), saved = item.saved)
                    }.getOrElse { AirState.Error(it.message ?: "Resultado indisponível.") }
                    else -> AirState.Error(item.message)
                }
            }
        }
    }

    fun save(locationName: String?) {
        val current = mutableState.value as? AirState.Result ?: return
        if (current.busy || current.saved) return
        val id = entryId
        mutableState.value = current.copy(busy = true, message = null)
        task = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val app = getApplication<Application>()
                    val directory = BioVisionStorage.filesDir(app)
                    val crypto = BioVisionStorage.crypto(app)
                    val result = current.analysis
                    if (result.annotatedVideo != null) SavedVideoRepository(directory, crypto).save(
                        result.annotatedVideo, emptyList(), history.get(id.orEmpty())?.locationName ?: locationName, result.summary)
                    else SavedPhotoRepository(directory, crypto).save(result.annotatedPhoto, emptyList(),
                        history.get(id.orEmpty())?.locationName ?: locationName, result.summary)
                    id?.let { history.update(it) { item -> item.copy(saved = true) } }
                }
                mutableState.value = current.copy(saved = true, message = "Salvo neste dispositivo.")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(message = "Não foi possível salvar: ${error.message}")
            }
        }
    }

    fun export(uri: Uri) {
        val current = mutableState.value as? AirState.Result ?: return
        if (current.busy) return
        mutableState.value = current.copy(busy = true, message = null)
        task = viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val source = current.analysis.annotatedVideo ?: current.analysis.annotatedPhoto
                    getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
                        source.inputStream().use { it.copyTo(out) }
                    } ?: error("Destino indisponível.")
                }
                mutableState.value = current.copy(message = "Arquivo exportado com as marcações.")
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                mutableState.value = current.copy(message = "Não foi possível exportar: ${error.message}")
            }
        }
    }

    fun dismiss() {
        if ((mutableState.value as? AirState.Result)?.busy == true) return
        generation++
        observer?.cancel()
        observer = null
        entryId = null
        mutableState.value = AirState.Idle
    }
    override fun onCleared() {
        observer?.cancel()
        super.onCleared()
    }
}
