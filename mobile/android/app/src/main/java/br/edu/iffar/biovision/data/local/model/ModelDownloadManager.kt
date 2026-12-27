package br.edu.iffar.biovision.data.local.model

import android.content.Context
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

sealed interface ModelDownloadState {
    object Idle : ModelDownloadState
    data class Downloading(val progress: Float, val downloadedBytes: Long, val totalBytes: Long) : ModelDownloadState
    object Installed : ModelDownloadState
    data class Error(val message: String) : ModelDownloadState
}

enum class AiModel(
    val id: String,
    val title: String,
    val description: String,
    val fileName: String,
    val downloadUrl: String?,
    val isBundled: Boolean = false,
    val approxSize: String = ""
) {
    AUDIO(
        id = "audio",
        title = "BioVision Sound",
        description = "Reconheça a espécie pelo som",
        fileName = "acoustic_model_v2.4_fp32.tflite",
        downloadUrl = null,
        isBundled = true,
        approxSize = "49 MB"
    ),
    IMAGE(
        id = "image",
        title = "Reconhecer Imagens",
        description = "Reconheça espécies em imagens",
        fileName = "biovision_species.onnx",
        downloadUrl = "https://pub-f93efa5f6b7147098cb13f4043621af5.r2.dev/biovision_species.onnx",
        isBundled = false,
        approxSize = "210 MB"
    ),
    VIDEO(
        id = "video",
        title = "Reconhecer Vídeos",
        description = "Reconhece espécies em vídeo",
        fileName = "yolo11x.onnx",
        downloadUrl = "https://pub-f93efa5f6b7147098cb13f4043621af5.r2.dev/yolo11x.onnx",
        isBundled = false,
        approxSize = "217 MB"
    ),
    AIR(
        id = "air",
        title = "BioVision AIR",
        description = "Contagem local de humanos, bovinos e equinos",
        fileName = "yolo11n.onnx",
        downloadUrl = null,
        isBundled = true,
        approxSize = "10 MB"
    );

    companion object {
        fun fromId(id: String): AiModel? = entries.firstOrNull { it.id == id }
    }
}

class ModelDownloadManager(private val context: Context) {
    private val scope = CoroutineScope(Dispatchers.IO)
    private val modelsFolder get() = BioVisionStorage.modelsDir(context)

    private val _states = mutableMapOf<String, MutableStateFlow<ModelDownloadState>>()

    init {
        if (!modelsFolder.exists()) {
            modelsFolder.mkdirs()
        }
        AiModel.entries.forEach { model ->
            val initial = if (isInstalledInternal(model)) {
                ModelDownloadState.Installed
            } else {
                ModelDownloadState.Idle
            }
            _states[model.id] = MutableStateFlow(initial)
        }
        scope.launch {
            val app = context.applicationContext as br.edu.iffar.biovision.BioVisionApplication
            app.notificationHistory.entries.collect { entries ->
                AiModel.entries.forEach { model ->
                    val job = entries.firstOrNull { it.kind == "download" && it.modelId == model.id }
                    _states[model.id]?.value = when {
                        job?.active == true -> ModelDownloadState.Downloading(job.progress.coerceAtLeast(0) / 100f, 0, 0)
                        isInstalledInternal(model) -> ModelDownloadState.Installed
                        job?.status == "error" -> ModelDownloadState.Error(job.message)
                        else -> ModelDownloadState.Idle
                    }
                }
            }
        }
    }

    fun getState(model: AiModel): StateFlow<ModelDownloadState> {
        val flow = _states.getOrPut(model.id) {
            val initial = if (isInstalledInternal(model)) ModelDownloadState.Installed else ModelDownloadState.Idle
            MutableStateFlow(initial)
        }
        // Atualiza caso o arquivo tenha sido adicionado ou removido fora do manager
        if (flow.value !is ModelDownloadState.Downloading) {
            val installed = isInstalledInternal(model)
            if (installed && flow.value !is ModelDownloadState.Installed) {
                flow.value = ModelDownloadState.Installed
            } else if (!installed && flow.value is ModelDownloadState.Installed) {
                flow.value = ModelDownloadState.Idle
            }
        }
        return flow.asStateFlow()
    }

    fun isInstalled(model: AiModel): Boolean = isInstalledInternal(model)

    fun getModelFile(model: AiModel): File? {
        if (model.isBundled || model == AiModel.AIR) return null
        val target = File(modelsFolder, model.fileName)
        if (target.isFile && target.length() > MINIMUM_VALID_BYTES) return target

        // Compatibilidade com nome anterior se aplicável
        if (model == AiModel.IMAGE) {
            val legacy = File(modelsFolder, "biovision_species_v1.fp16.onnx")
            if (legacy.isFile && legacy.length() > MINIMUM_VALID_BYTES) return legacy
        }
        return null
    }

    @Synchronized
    fun startDownload(model: AiModel) {
        if (model.isBundled || model.downloadUrl == null || isInstalled(model)) return
        br.edu.iffar.biovision.data.local.notifications.BackgroundTasks.enqueueDownload(context, model)
    }

    fun cancelDownload(model: AiModel) {
        val app = context.applicationContext as br.edu.iffar.biovision.BioVisionApplication
        val item = app.notificationHistory.entries.value.firstOrNull { it.modelId == model.id && it.active } ?: return
        scope.launch { br.edu.iffar.biovision.data.local.notifications.BackgroundTasks.delete(context, item.id) }
    }

    suspend fun downloadInWorker(model: AiModel, jobId: String, onProgress: (Float, Long, Long) -> Unit) {
        require(model.downloadUrl != null && model != AiModel.AIR)
        downloadStream(model.downloadUrl, File(modelsFolder, "${model.fileName}.$jobId.downloading"),
            File(modelsFolder, model.fileName), onProgress)
    }

    private fun isInstalledInternal(model: AiModel): Boolean {
        if (model.isBundled) return true
        val target = File(modelsFolder, model.fileName)
        if (target.isFile && target.length() > MINIMUM_VALID_BYTES) return true

        if (model == AiModel.IMAGE) {
            val legacy = File(modelsFolder, "biovision_species_v1.fp16.onnx")
            if (legacy.isFile && legacy.length() > MINIMUM_VALID_BYTES) return true
        }
        return false
    }

    private suspend fun downloadStream(
        urlStr: String,
        tempFile: File,
        destinationFile: File,
        onProgress: (Float, Long, Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        tempFile.delete()
        val url = URL(urlStr)
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 20000
        connection.readTimeout = 40000
        connection.instanceFollowRedirects = true
        connection.setRequestProperty("User-Agent", "BioVision-Android-Client/1.0")

        try {
            connection.connect()
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IOException("Erro no servidor: código $code")
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0 } ?: 220_000_000L
            val expectedBytes = connection.contentLengthLong
            var downloaded = 0L

            connection.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    var lastUpdate = 0L

                    while (input.read(buffer).also { read = it } != -1) {
                        currentCoroutineContext().ensureActive()
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate >= 100 || downloaded >= totalBytes) {
                            lastUpdate = now
                            val progress = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            onProgress(progress, downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            currentCoroutineContext().ensureActive()
            if (tempFile.length() < MINIMUM_VALID_BYTES ||
                (expectedBytes > 0 && downloaded != expectedBytes)) {
                tempFile.delete()
                throw IOException("Arquivo baixado parece incompleto.")
            }

            destinationFile.delete()
            if (!tempFile.renameTo(destinationFile)) {
                tempFile.copyTo(destinationFile, overwrite = true)
                tempFile.delete()
            }
        } finally {
            connection.disconnect()
            if (tempFile.exists()) {
                tempFile.delete()
            }
        }
    }

    companion object {
        private const val MINIMUM_VALID_BYTES = 50_000_000L
    }
}
