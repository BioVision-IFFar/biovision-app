package br.edu.iffar.biovision.data.local.recognition

import android.content.Context
import br.edu.iffar.biovision.data.local.AccountStorage
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class RecognitionHistoryRepository(private val context: Context) {
    private val gson = Gson()
    private var activeDirectory: File? = null
    private var historyFile: File? = null
    private val scope = CoroutineScope(Dispatchers.IO)

    private val _history = MutableStateFlow<List<BirdNetRecognition>>(emptyList())
    val history: StateFlow<List<BirdNetRecognition>>
        get() {
            refreshForCurrentAccount()
            return _history.asStateFlow()
        }

    fun addRecognitions(newRecognitions: List<BirdNetRecognition>) {
        refreshForCurrentAccount()
        _history.update { current ->
            val updated = (newRecognitions + current)
                .distinctBy { "${it.sourceType.orEmpty()}:${it.scientificName}" }
                .take(10)
            saveHistory(updated)
            updated
        }
    }

    private fun loadHistory(): List<BirdNetRecognition> {
        return try {
            val file = historyFile ?: return emptyList()
            if (file.exists()) {
                val json = file.readText()
                val type = object : TypeToken<List<BirdNetRecognition>>() {}.type
                gson.fromJson(json, type) ?: emptyList()
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    private fun saveHistory(list: List<BirdNetRecognition>) {
        val targetFile = historyFile ?: return
        scope.launch {
            try {
                val json = gson.toJson(list)
                targetFile.writeText(json)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun refreshForCurrentAccount() {
        val directory = AccountStorage.filesDir(context)
        if (directory == activeDirectory) return
        activeDirectory = directory
        historyFile = File(directory, "recognition_history.json")
        _history.value = loadHistory()
    }

    fun clearLocalState() {
        activeDirectory = null
        historyFile = null
        _history.value = emptyList()
    }
}
