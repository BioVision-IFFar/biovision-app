package br.edu.iffar.biovision.data.local.recognition

import android.content.Context
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.security.EncryptedFileStore
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.data.local.storage.StorageLayout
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
            val json = EncryptedFileStore(BioVisionStorage.crypto(context))
                .readText(file, StorageLayout.AAD_RECOGNITION_HISTORY, allowLegacyPlaintext = true)
                ?: return emptyList()
            val type = object : TypeToken<List<BirdNetRecognition>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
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
                EncryptedFileStore(BioVisionStorage.crypto(context))
                    .writeText(targetFile, json, StorageLayout.AAD_RECOGNITION_HISTORY)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    @Synchronized
    fun reload() {
        historyFile = BioVisionStorage.layout(context).recognitionHistoryFile
        _history.value = loadHistory()
    }

    @Synchronized
    fun refreshForCurrentAccount() {
        val target = BioVisionStorage.layout(context).recognitionHistoryFile
        if (target == historyFile) return
        historyFile = target
        _history.value = loadHistory()
    }

    @Synchronized
    fun clearLocalState() {
        historyFile = null
        _history.value = emptyList()
    }
}
