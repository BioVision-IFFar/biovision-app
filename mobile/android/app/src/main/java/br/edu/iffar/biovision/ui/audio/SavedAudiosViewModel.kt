package br.edu.iffar.biovision.ui.audio

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import br.edu.iffar.biovision.data.local.audio.SavedAudioRepository
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SavedAudiosViewModel(application: Application) : AndroidViewModel(application) {
    private fun repository() = SavedAudioRepository(
        BioVisionStorage.filesDir(getApplication()),
        BioVisionStorage.crypto(getApplication())
    )
    private var records = emptyList<SavedAudioUiModel>()
    private var query = ""
    private var newestFirst = true

    private val _savedAudios = MutableStateFlow<Map<String, List<SavedAudioUiModel>>>(emptyMap())
    val savedAudios: StateFlow<Map<String, List<SavedAudioUiModel>>> = _savedAudios.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            records = withContext(Dispatchers.IO) { repository().all().map { it.toUiModel() } }
            filter()
        }
    }

    fun search(value: String) {
        query = value
        filter()
    }

    fun toggleOrder() {
        newestFirst = !newestFirst
        filter()
    }

    private fun filter() {
        val locale = Locale.forLanguageTag("pt-BR")
        val today = SimpleDateFormat("yyyy-MM-dd", locale).format(Date())
        val filtered = records.filter {
            "${it.dateLabel} ${it.fullLocation} ${it.searchText}".contains(query.trim(), ignoreCase = true)
        }
        _savedAudios.value = (if (newestFirst) filtered else filtered.reversed()).groupBy {
            val date = Date(it.createdAt)
            if (SimpleDateFormat("yyyy-MM-dd", locale).format(date) == today) "Hoje"
            else SimpleDateFormat("MMMM yyyy", locale).format(date)
        }
    }
}
