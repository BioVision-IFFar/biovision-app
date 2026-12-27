package br.edu.iffar.biovision.ui.photo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.data.local.video.SavedVideoRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PhotoDetailViewModel(application: Application) : AndroidViewModel(application) {
    private fun photoRepository() = SavedPhotoRepository(
        BioVisionStorage.filesDir(getApplication()),
        BioVisionStorage.crypto(getApplication())
    )
    private fun videoRepository() = SavedVideoRepository(
        BioVisionStorage.filesDir(getApplication()),
        BioVisionStorage.crypto(getApplication())
    )

    private val _photoInfo = MutableStateFlow<SavedPhotoUiModel?>(null)
    val photoInfo: StateFlow<SavedPhotoUiModel?> = _photoInfo.asStateFlow()

    private val _identifications = MutableStateFlow<List<PhotoIdentificationUiModel>>(emptyList())
    val identifications: StateFlow<List<PhotoIdentificationUiModel>> = _identifications.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun loadPhotoDetails(mediaId: String) {
        viewModelScope.launch {
            _photoInfo.value = null
            _identifications.value = emptyList()
            _error.value = null

            val photoRecord = withContext(Dispatchers.IO) { photoRepository().find(mediaId) }
            if (photoRecord != null) {
                val date = Date(photoRecord.createdAt)
                _photoInfo.value = SavedPhotoUiModel(
                    id = photoRecord.id,
                    dateLabel = SimpleDateFormat("MMM. d", Locale("pt", "BR")).format(date),
                    fullLocation = photoRecord.locationName ?: "Localização não registrada",
                    time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(date),
                    statusLabel = if (photoRecord.airCount != null) "Contagem AIR" else "Foto capturada",
                    photoFilePath = photoRecord.file.absolutePath,
                    identificationsCount = photoRecord.recognitions.size,
                    isVideo = false,
                    videoFilePath = null,
                    airCount = photoRecord.airCount
                )
                _identifications.value = photoRecord.recognitions.mapIndexed { idx, rec ->
                    PhotoIdentificationUiModel(
                        id = idx.toString(),
                        commonName = rec.commonName,
                        scientificName = rec.scientificName,
                        certainty = rec.confidence,
                        imageUrl = rec.imageUrl
                    )
                }
                return@launch
            }

            val videoRecord = withContext(Dispatchers.IO) { videoRepository().find(mediaId) }
            if (videoRecord != null) {
                val date = Date(videoRecord.createdAt)
                _photoInfo.value = SavedPhotoUiModel(
                    id = videoRecord.id,
                    dateLabel = SimpleDateFormat("MMM. d", Locale("pt", "BR")).format(date),
                    fullLocation = videoRecord.locationName ?: "Localização não registrada",
                    time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(date),
                    statusLabel = if (videoRecord.airCount != null) "Contagem AIR" else "Vídeo gravado",
                    photoFilePath = (videoRecord.thumbnailFile ?: videoRecord.file).absolutePath,
                    identificationsCount = videoRecord.recognitions.size,
                    isVideo = true,
                    videoFilePath = videoRecord.file.absolutePath,
                    airCount = videoRecord.airCount
                )
                _identifications.value = videoRecord.recognitions.mapIndexed { idx, rec ->
                    PhotoIdentificationUiModel(
                        id = idx.toString(),
                        commonName = rec.commonName,
                        scientificName = rec.scientificName,
                        certainty = rec.confidence,
                        imageUrl = rec.imageUrl
                    )
                }
                return@launch
            }

            _error.value = "Mídia salva não encontrada neste dispositivo."
        }
    }

    fun deletePhoto(onSuccess: () -> Unit) {
        val info = _photoInfo.value ?: return
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                if (info.isVideo) {
                    videoRepository().delete(info.id)
                } else {
                    photoRepository().delete(info.id)
                }
            }
            if (deleted) {
                (getApplication<Application>() as BioVisionApplication)
                    .todaySpeciesRepository
                    .refresh()
                withContext(Dispatchers.Main) { onSuccess() }
            }
        }
    }
}
