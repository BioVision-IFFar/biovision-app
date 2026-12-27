package br.edu.iffar.biovision.data.local.notifications

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.air.AirAnalyzer
import br.edu.iffar.biovision.data.local.air.AirCategory
import br.edu.iffar.biovision.data.local.audio.BirdNetRecognition
import br.edu.iffar.biovision.data.local.model.AiModel
import br.edu.iffar.biovision.data.local.video.VideoSpeciesRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

class BioVisionWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app = context.applicationContext as BioVisionApplication
    private val history get() = app.notificationHistory
    private val entryId get() = inputData.getString("entryId") ?: id.toString()

    private fun foreground(item: LocalNotification): ForegroundInfo {
        val type = if (item.kind in listOf("video", "air") && Build.VERSION.SDK_INT >= 35)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        return ForegroundInfo(id.hashCode().and(0x7fffffff).coerceAtLeast(1),
            DeviceNotifications.build(applicationContext, item, ongoing = true), type)
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val initial = history.get(entryId) ?: return@withContext Result.success()
        if (!initial.active) return@withContext Result.success()
        try {
            val running = history.update(entryId) {
                it.copy(status = "running", message = when (it.kind) {
                    "air" -> "Preparando contagem"
                    "video" -> "Analisando video"
                    else -> "Baixando modelo"
                })
            } ?: return@withContext Result.success()
            setForeground(foreground(running))
            val ready = if (initial.kind == "download") {
                val model = AiModel.fromId(initial.modelId.orEmpty()) ?: error("Modelo desconhecido")
                var lastUpdate = 0L
                app.modelDownloadManager.downloadInWorker(model, entryId) { progress, _, _ ->
                    val now = System.currentTimeMillis()
                    if (now - lastUpdate >= 1000 || progress >= 1f) {
                        lastUpdate = now
                        history.update(entryId) { it.copy(progress = (progress * 100).toInt(),
                            message = "Baixando: ${(progress * 100).toInt()}%") }?.let {
                            setForegroundAsync(foreground(it))
                        }
                    }
                }
                history.update(entryId) { it.copy(status = "ready", progress = 100, message = "Download concluido. Modelo pronto para usar.") }
            } else if (initial.kind == "air") {
                val result = videoMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    // A resumed export must not reuse a partially written MP4.
                    val output = File(history.jobDirectory(entryId), "result")
                    output.deleteRecursively()
                    var lastUpdate = 0L
                    AirAnalyzer(applicationContext).analyze(
                        File(initial.mediaPath ?: error("Mídia indisponível")), initial.airIsVideo,
                        AirCategory.valueOf(initial.airCategory ?: error("Categoria indisponível")),
                        outputDirectory = output
                    ) { progress, message ->
                        val now = System.currentTimeMillis()
                        if (now - lastUpdate >= 500 || progress >= 0.9f) {
                            lastUpdate = now
                            history.update(entryId) { it.copy(progress = (progress * 100).toInt(), message = message) }
                                ?.let { setForegroundAsync(foreground(it)) }
                        }
                    }
                }
                currentCoroutineContext().ensureActive()
                val stored = StoredAirResult(result.summary, result.annotatedPhoto.absolutePath,
                    result.crop?.absolutePath, result.annotatedVideo?.absolutePath)
                history.update(entryId) { it.copy(status = "ready", progress = 100,
                    title = "Contagem AIR pronta", message = "${result.summary.category}: ${result.summary.count}" +
                        if (initial.airIsVideo) " indivíduos estimados" else " detectados na foto",
                    airResult = stored) }
            } else {
                val species = videoMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    val recognizer = VideoSpeciesRecognizer(applicationContext)
                    try {
                        recognizer.recognize(File(initial.mediaPath ?: error("Video indisponivel"))) { currentFrame, totalFrames ->
                            val progressPercent = (currentFrame * 100 / totalFrames).coerceIn(1, 99)
                            val updated = history.update(entryId) {
                                it.copy(
                                    progress = progressPercent,
                                    message = "Analisando quadro $currentFrame de $totalFrames ($progressPercent%)"
                                )
                            }
                            if (updated != null) {
                                setForegroundAsync(foreground(updated))
                            }
                        }
                    } finally {
                        recognizer.close()
                    }
                }
                currentCoroutineContext().ensureActive()
                if (history.get(entryId) == null) return@withContext Result.success()
                app.recognitionHistoryRepository.addRecognitions(species.map {
                    BirdNetRecognition(it.scientificName, it.commonNames, (it.confidence * 100).roundToInt(),
                        imageUrl = it.speciesImageUrl, sourceType = "video")
                })
                species.forEach {
                    app.userDiscoveryRepository.markDiscovered(it.scientificName, it.displayName, "video",
                        "yolo11x", initial.createdAt, initial.locationName, parentNotificationId = entryId)
                }
                history.update(entryId) { it.copy(status = "ready", progress = 100, title = "Reconhecimento pronto",
                    message = species.joinToString { result -> result.displayName }, species = species) }
            }
            if (ready != null) history.notifyDevice(entryId)
            Result.success()
        } catch (e: CancellationException) {
            history.update(entryId) { it.copy(status = "queued", message = "Aguardando retomada") }
            throw e
        } catch (e: Exception) {
            history.update(entryId) { it.copy(status = "error", message = e.message ?: "Nao foi possivel concluir a tarefa.") }
            history.notifyDevice(entryId)
            Result.failure()
        } finally {
            if (initial.kind == "air" && history.get(entryId) == null) {
                withContext(kotlinx.coroutines.NonCancellable) {
                    history.jobDirectory(entryId).deleteRecursively()
                }
            }
        }
    }

    companion object { private val videoMutex = Mutex() }
}
