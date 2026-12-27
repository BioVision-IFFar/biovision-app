package br.edu.iffar.biovision.ui.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognizer
import br.edu.iffar.biovision.data.local.audio.SpectrumAnalyzer
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.audio.WavRecorder
import br.edu.iffar.biovision.data.local.audio.AudioFileDecoder
import android.net.Uri
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import br.edu.iffar.biovision.util.LocationHelper
import br.edu.iffar.biovision.data.local.recognition.RecognitionHistoryRepository
import br.edu.iffar.biovision.data.local.species.SpeciesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.ArrayDeque

data class AudioUiState(
    val isImported: Boolean = false,
    val isRecording: Boolean = false,
    val isPaused: Boolean = false,
    val locationName: String? = null,
    val isLocating: Boolean = false,
    val isProcessing: Boolean = false,
    val elapsedSeconds: Int = 0,
    val spectrum: List<Float> = emptyList(),
    val spectrogram: List<List<Float>> = emptyList(),
    val recognitions: List<BirdNetRecognition> = emptyList(),
    val temporaryFile: File? = null,
    val savedFile: File? = null,
    val isSaved: Boolean = false,
    val isPlaying: Boolean = false,
    val errorMessage: String? = null
)

class AudioIdViewModel(
    private val appContext: Context,
    speciesRepository: SpeciesRepository,
    private val historyRepository: RecognitionHistoryRepository
) : ViewModel() {
    private val recognizer = BirdNetRecognizer(appContext, speciesRepository)
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(AudioUiState())
    val state: kotlinx.coroutines.flow.StateFlow<AudioUiState> = _state

    private var audioRecord: AudioRecord? = null
    private var recorder: WavRecorder? = null
    private var recordingJob: Job? = null
    private var recognitionJob: Job? = null
    private var recognitionChannel: Channel<FloatArray>? = null
    private var mediaPlayer: android.media.MediaPlayer? = null
    private var savingJob: Job? = null
    private var cleanupJob: Job? = null
    private var locationJob: Job? = null
    private var importJob: Job? = null
    private var importedUri: Uri? = null

    fun importAudio(uri: Uri, locationName: String?) {
        cleanupJob?.takeIf { it.isActive }?.let { cleanup ->
            viewModelScope.launch { cleanup.join(); importAudio(uri, locationName) }
            return
        }
        if (importedUri == uri && _state.value.temporaryFile != null) return
        if (importedUri != null || _state.value.isRecording) {
            dismiss()
            viewModelScope.launch { cleanupJob?.join(); importAudio(uri, locationName) }
            return
        }
        importedUri = uri
        val directory = File(appContext.cacheDir, "audio_preview").apply { mkdirs() }
        val wav = File.createTempFile("shared_", ".wav", directory)
        _state.value = AudioUiState(isImported = true, isProcessing = true, temporaryFile = wav,
            locationName = locationName?.takeUnless { it.startsWith("LOCALIZAÇÃO", ignoreCase = true) })
        importJob = viewModelScope.launch {
            try {
                val seconds = AudioFileDecoder.decodeShared(appContext, uri, wav) { samples, elapsed ->
                    val results = recognizer.recognize(samples)
                    publishRecognitions(results)
                    _state.update { it.copy(elapsedSeconds = elapsed) }
                }
                _state.update { it.copy(elapsedSeconds = seconds) }
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (error: Exception) {
                wav.delete()
                _state.update { it.copy(temporaryFile = null,
                    errorMessage = error.message ?: "Não foi possível ler este áudio. Escolha um formato compatível com o Android.") }
            } finally { _state.update { it.copy(isProcessing = false) } }
        }
    }

    private suspend fun publishRecognitions(results: List<BirdNetRecognition>) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (results.isEmpty()) return
        val merged = (_state.value.recognitions + results).sortedByDescending { it.confidence }.distinctBy { it.scientificName }
        _state.update { it.copy(recognitions = merged) }
        historyRepository.addRecognitions(results.take(1))
        val discoveries = (appContext.applicationContext as? BioVisionApplication)?.userDiscoveryRepository
        results.forEach { recognition ->
            discoveries?.markDiscovered(recognition.scientificName, recognition.displayName, "audio", "birdnet",
                System.currentTimeMillis(), _state.value.locationName)
        }
    }

    fun start() {
        cleanupJob?.takeIf { it.isActive }?.let { cleanup ->
            viewModelScope.launch { cleanup.join(); start() }
            return
        }
        if (_state.value.isRecording || _state.value.isProcessing) return
        locationJob?.takeIf { it.isActive }?.let { previousLocation ->
            previousLocation.cancel()
            viewModelScope.launch { previousLocation.join(); start() }
            return
        }
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.value = _state.value.copy(errorMessage = "Permissao do microfone nao concedida.")
            return
        }

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            _state.value = _state.value.copy(errorMessage = "O microfone nao suporta a captura de audio.")
            return
        }

        val file = File(
            appContext.cacheDir,
            "audio_preview/preview_${System.currentTimeMillis()}.wav"
        )
        importedUri = null
        runCatching {
            _state.value.temporaryFile?.delete()
            mediaPlayer?.release()
            mediaPlayer = null
            file.parentFile?.mkdirs()
            val localRecorder = WavRecorder(file, SAMPLE_RATE)
            val localAudioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, WINDOW_SAMPLES * 2)
            )
            recorder = localRecorder
            audioRecord = localAudioRecord
            recognitionChannel = Channel(capacity = 1)
            _state.value = AudioUiState(
                isRecording = true,
                temporaryFile = file,
                spectrum = List(SpectrumAnalyzer.DISPLAY_BINS) { 0f }
            )
            updateRecordingLocation()

            recognitionJob = viewModelScope.launch(Dispatchers.Default) {
                val channel = recognitionChannel ?: return@launch
                for (segment in channel) {
                    _state.update { it.copy(isProcessing = true) }
                    val results = runCatching { recognizer.recognize(segment) }
                        .getOrElse {
                            _state.update { it.copy(errorMessage = "Falha ao reconhecer o audio.") }
                            emptyList()
                        }
                    publishRecognitions(results)
                    _state.update { it.copy(isProcessing = !it.isRecording) }
                }
            }

            recordingJob = viewModelScope.launch(Dispatchers.IO) {
                localRecorder.start()
                localAudioRecord.startRecording()
                val buffer = ShortArray(4096)
                val recognitionWindow = ShortArray(WINDOW_SAMPLES)
                val analysisWindow = ShortArray(SpectrumAnalyzer.FFT_SIZE)
                val spectrogramHistory = ArrayDeque<List<Float>>()
                var recognitionSize = 0
                var analysisSize = 0
                var visualizationCounter = 0
                var nextRecognitionAtMs = 0L
                var capturedSamples = 0L
                var microphonePaused = false

                try {
                    while (isActive && _state.value.isRecording) {
                        if (_state.value.isPaused) {
                            if (!microphonePaused) {
                                localAudioRecord.stop()
                                microphonePaused = true
                            }
                            delay(30)
                            continue
                        }
                        if (microphonePaused) {
                            localAudioRecord.startRecording()
                            microphonePaused = false
                        }
                        val read = localAudioRecord.read(buffer, 0, buffer.size)
                        if (read <= 0) continue
                        if (_state.value.isPaused) continue
                        localRecorder.write(buffer, read)

                        capturedSamples += read
                        val elapsed = (capturedSamples / SAMPLE_RATE).toInt()
                        var sourceOffset = 0
                        while (sourceOffset < read) {
                            val copyCount = minOf(
                                read - sourceOffset,
                                SpectrumAnalyzer.FFT_SIZE - analysisSize
                            )
                            buffer.copyInto(
                                destination = analysisWindow,
                                destinationOffset = analysisSize,
                                startIndex = sourceOffset,
                                endIndex = sourceOffset + copyCount
                            )
                            analysisSize += copyCount
                            sourceOffset += copyCount

                            if (analysisSize == SpectrumAnalyzer.FFT_SIZE) {
                                val column = SpectrumAnalyzer.column(
                                    analysisWindow,
                                    analysisWindow.size
                                ).toList()
                                spectrogramHistory.addLast(column)
                                while (spectrogramHistory.size > SPECTROGRAM_COLUMNS) {
                                    spectrogramHistory.removeFirst()
                                }

                                visualizationCounter++
                                if (visualizationCounter >= 2) {
                                    visualizationCounter = 0
                                    _state.update { it.copy(
                                        elapsedSeconds = elapsed,
                                        spectrum = column,
                                        spectrogram = spectrogramHistory.toList()
                                    ) }
                                }

                                val overlap = SpectrumAnalyzer.FFT_SIZE / 2
                                System.arraycopy(
                                    analysisWindow,
                                    SpectrumAnalyzer.FFT_SIZE - overlap,
                                    analysisWindow,
                                    0,
                                    overlap
                                )
                                analysisSize = overlap
                            }
                        }

                        val overflow = (recognitionSize + read - WINDOW_SAMPLES).coerceAtLeast(0)
                        if (overflow > 0) {
                            val remaining = recognitionSize - overflow
                            if (remaining > 0) {
                                System.arraycopy(
                                    recognitionWindow,
                                    overflow,
                                    recognitionWindow,
                                    0,
                                    remaining
                                )
                            }
                            recognitionSize = remaining
                        }
                        buffer.copyInto(
                            destination = recognitionWindow,
                            destinationOffset = recognitionSize,
                            startIndex = 0,
                            endIndex = read
                        )
                        recognitionSize += read

                        val now = SystemClock.elapsedRealtime()
                        if (recognitionSize >= MIN_RECOGNITION_SAMPLES && now >= nextRecognitionAtMs) {
                            val snapshot = FloatArray(WINDOW_SAMPLES)
                            val snapshotStart = WINDOW_SAMPLES - recognitionSize
                            for (index in 0 until recognitionSize) {
                                snapshot[snapshotStart + index] = recognitionWindow[index] / 32768f
                            }
                            recognitionChannel?.trySend(snapshot)
                            nextRecognitionAtMs = now + RECOGNITION_HOP_MILLIS
                        }
                    }
                } finally {
                    runCatching { localAudioRecord.stop() }
                    localAudioRecord.release()
                    localRecorder.finish()
                }
            }
        }.onFailure {
            audioRecord?.release()
            audioRecord = null
            recorder?.abort()
            recorder = null
            file.delete()
            _state.value = _state.value.copy(
                isRecording = false,
                errorMessage = "Nao foi possivel iniciar a gravacao."
            )
        }
    }

    fun stop() {
        if (!_state.value.isRecording) return
        _state.value = _state.value.copy(isRecording = false, isProcessing = true)
        viewModelScope.launch {
            recordingJob?.join()
            recognitionChannel?.close()
            recognitionJob?.join()
            recordingJob = null
            recognitionJob = null
            recognitionChannel = null
            _state.value = _state.value.copy(isProcessing = false)
        }
    }

    fun pauseForExit() {
        if (_state.value.isRecording) _state.update { it.copy(isPaused = true) }
        runCatching { if (mediaPlayer?.isPlaying == true) mediaPlayer?.pause() }
        _state.update { it.copy(isPlaying = false) }
    }

    fun updateRecordingLocation() {
        if (!_state.value.isRecording || _state.value.locationName != null || locationJob?.isActive == true) return
        val helper = LocationHelper(appContext)
        if (!helper.hasLocationPermission()) return
        _state.update { it.copy(isLocating = true) }
        locationJob = viewModelScope.launch {
            try {
                val location = helper.getCurrentLocationDetails(fresh = true)
                _state.update { it.copy(locationName = location?.toFullString()) }
            } finally {
                _state.update { it.copy(isLocating = false) }
            }
        }
    }

    fun toggleRecordingPause() {
        if (_state.value.isRecording) _state.update { it.copy(isPaused = !it.isPaused) }
    }

    fun save() {
        val snapshot = _state.value
        val source = snapshot.temporaryFile ?: return
        if (snapshot.isRecording || snapshot.isProcessing || snapshot.isSaved ||
            recordingJob?.isActive == true || recognitionJob?.isActive == true) return
        _state.value = snapshot.copy(isProcessing = true, errorMessage = null)
        savingJob = viewModelScope.launch {
            try {
                locationJob?.join()
                val recordingLocation = _state.value.locationName
                val saved = withContext(Dispatchers.IO) {
                    SavedAudioRepository(
                        BioVisionStorage.filesDir(appContext),
                        BioVisionStorage.crypto(appContext)
                    ).save(source, snapshot.recognitions, recordingLocation)
                }
                _state.value = _state.value.copy(
                    savedFile = saved.file,
                    isSaved = true
                )
                (appContext.applicationContext as? BioVisionApplication)
                    ?.todaySpeciesRepository
                    ?.refresh()
            } catch (exception: kotlinx.coroutines.CancellationException) {
                throw exception
            } catch (_: Exception) {
                _state.value = _state.value.copy(errorMessage = "Nao foi possivel salvar o audio.")
            } finally {
                _state.value = _state.value.copy(isProcessing = false)
            }
        }
    }

    fun togglePlayback() {
        val file = _state.value.savedFile ?: _state.value.temporaryFile ?: return
        if (mediaPlayer?.isPlaying == true) {
            mediaPlayer?.pause()
            _state.value = _state.value.copy(isPlaying = false)
            return
        }
        mediaPlayer?.let { player ->
            runCatching { player.start() }
                .onSuccess { _state.update { it.copy(isPlaying = true) } }
                .onFailure { _state.update { it.copy(errorMessage = "Nao foi possivel reproduzir o audio.") } }
            return
        }
        mediaPlayer?.release()
        mediaPlayer = android.media.MediaPlayer().apply {
            setDataSource(file.absolutePath)
            setOnCompletionListener {
                _state.value = _state.value.copy(isPlaying = false)
                release()
                mediaPlayer = null
            }
            prepare()
            start()
        }
        _state.value = _state.value.copy(isPlaying = true)
    }

    fun dismiss() {
        if (cleanupJob?.isActive == true) return
        val temporaryFile = _state.value.temporaryFile
        importJob?.cancel()
        _state.update { it.copy(isRecording = false, isProcessing = true) }
        cleanupJob = viewModelScope.launch {
            importJob?.join()
            importJob = null
            importedUri = null
            savingJob?.join()
            locationJob?.cancel()
            locationJob?.join()
            locationJob = null
            recordingJob?.join()
            recognitionChannel?.close()
            recognitionJob?.join()
            recordingJob = null
            recognitionJob = null
            recognitionChannel = null
            mediaPlayer?.release()
            mediaPlayer = null
            temporaryFile?.delete()
            _state.value = AudioUiState()
        }
    }

    override fun onCleared() {
        val file = _state.value.temporaryFile
        _state.update { it.copy(isRecording = false) }
        val jobs = listOfNotNull(importJob, recordingJob, recognitionJob, savingJob, locationJob, cleanupJob)
        jobs.forEach { it.cancel() }
        recognitionChannel?.close()
        mediaPlayer?.release()
        mediaPlayer = null
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            jobs.forEach { it.join() }
            file?.delete()
            recognizer.close()
        }
        super.onCleared()
    }

    companion object {
        fun factory(
            context: Context, 
            repository: SpeciesRepository, 
            historyRepository: RecognitionHistoryRepository
        ): androidx.lifecycle.ViewModelProvider.Factory =
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    if (modelClass.isAssignableFrom(AudioIdViewModel::class.java)) {
                        return AudioIdViewModel(context.applicationContext, repository, historyRepository) as T
                    }
                    throw IllegalArgumentException("ViewModel desconhecida: ${modelClass.name}")
                }
            }
        const val SAMPLE_RATE = 48_000
        const val WINDOW_SECONDS = 3
        const val WINDOW_SAMPLES = SAMPLE_RATE * WINDOW_SECONDS
        const val SPECTROGRAM_COLUMNS = 64
        const val MIN_RECOGNITION_SAMPLES = SAMPLE_RATE / 2
        const val RECOGNITION_HOP_MILLIS = 1_000L
    }
}
