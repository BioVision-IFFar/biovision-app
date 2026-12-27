package br.edu.iffar.biovision.ui.photo

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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

class SavedPhotosViewModel(application: Application) : AndroidViewModel(application) {
    private fun photoRepository() = SavedPhotoRepository(
        BioVisionStorage.filesDir(getApplication()),
        BioVisionStorage.crypto(getApplication())
    )
    private fun videoRepository() = SavedVideoRepository(
        BioVisionStorage.filesDir(getApplication()),
        BioVisionStorage.crypto(getApplication())
    )

    private val _savedPhotos = MutableStateFlow<Map<String, List<SavedPhotoUiModel>>>(emptyMap())
    val savedPhotos: StateFlow<Map<String, List<SavedPhotoUiModel>>> = _savedPhotos.asStateFlow()

    init {
        loadPhotos()
    }

    fun loadPhotos() {
        viewModelScope.launch {
            val photos = withContext(Dispatchers.IO) { photoRepository().all() }
            val videos = withContext(Dispatchers.IO) { videoRepository().all() }

            val locale = Locale.forLanguageTag("pt-BR")
            val today = SimpleDateFormat("yyyy-MM-dd", locale).format(Date())

            val photoItems = photos.map { record ->
                Triple(record.createdAt, false, record to null)
            }

            val videoItems = videos.map { record ->
                Triple(record.createdAt, true, null to record)
            }

            val allItems = (photoItems + videoItems).sortedByDescending { it.first }

            val list = allItems.map { (createdAt, isVideo, pair) ->
                val date = Date(createdAt)
                val dateLabel = SimpleDateFormat("MMM. d", Locale("pt", "BR")).format(date)
                val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
                val groupLabel = if (
                    SimpleDateFormat("yyyy-MM-dd", locale).format(date) == today
                ) {
                    "Hoje"
                } else {
                    SimpleDateFormat("MMMM yyyy", locale).format(date)
                }

                val uiModel = if (isVideo && pair.second != null) {
                    val record = pair.second!!
                    SavedPhotoUiModel(
                        id = record.id,
                        dateLabel = dateLabel,
                        fullLocation = record.locationName ?: "Localização não registrada",
                        time = time,
                        statusLabel = if (record.airCount != null) "Contagem AIR" else "Vídeo gravado",
                        photoFilePath = (record.thumbnailFile ?: record.file).absolutePath,
                        identificationsCount = record.recognitions.size,
                        isVideo = true,
                        videoFilePath = record.file.absolutePath,
                        airCount = record.airCount
                    )
                } else {
                    val record = pair.first!!
                    SavedPhotoUiModel(
                        id = record.id,
                        dateLabel = dateLabel,
                        fullLocation = record.locationName ?: "Localização não registrada",
                        time = time,
                        statusLabel = if (record.airCount != null) "Contagem AIR" else "Foto capturada",
                        photoFilePath = record.file.absolutePath,
                        identificationsCount = record.recognitions.size,
                        isVideo = false,
                        videoFilePath = null,
                        airCount = record.airCount
                    )
                }

                groupLabel to uiModel
            }

            _savedPhotos.value = list.groupBy({ it.first }, { it.second })
        }
    }
}
