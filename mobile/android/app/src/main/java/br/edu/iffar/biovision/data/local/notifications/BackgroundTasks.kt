package br.edu.iffar.biovision.data.local.notifications

import android.content.Context
import androidx.work.*
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.model.AiModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object BackgroundTasks {
    const val TAG = "biovision_background"

    suspend fun enqueueAir(context: Context, source: File, isVideo: Boolean,
                           category: br.edu.iffar.biovision.data.local.air.AirCategory,
                           location: String?): String = withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        val item = LocalNotification(kind = "air", title = "BioVision AIR · ${category.label}",
            message = "Aguardando contagem", status = "queued", locationName = location,
            airCategory = category.name, airIsVideo = isVideo)
        val directory = history.jobDirectory(item.id).apply { mkdirs() }
        try {
            val media = File(directory, if (isVideo) "source.mp4" else "source.image")
            source.copyTo(media, overwrite = false)
            history.add(item.copy(mediaPath = media.absolutePath))
            enqueue(context, item, network = false)
            item.id
        } catch (error: Exception) {
            history.remove(item.id)
            directory.deleteRecursively()
            throw error
        }
    }
    @Synchronized fun enqueueDownload(context: Context, model: AiModel) {
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        if (history.entries.value.any { it.kind == "download" && it.modelId == model.id && it.active }) return
        val item = LocalNotification(kind = "download", title = model.title,
            message = "Aguardando download", status = "queued", modelId = model.id)
        history.add(item)
        enqueue(context, item, network = true)
    }

    suspend fun enqueueVideo(context: Context, source: File, location: String?): String = withContext(Dispatchers.IO) {
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        val item = LocalNotification(kind = "video", title = "Reconhecimento de video",
            message = "Aguardando analise", status = "queued", locationName = location)
        val directory = history.jobDirectory(item.id).apply { mkdirs() }
        try {
            val media = File(directory, "video.mp4")
            source.copyTo(media, overwrite = false)
            history.add(item.copy(mediaPath = media.absolutePath))
            enqueue(context, item, network = false)
            item.id
        } catch (e: Exception) {
            history.remove(item.id)
            directory.deleteRecursively()
            throw e
        }
    }

    private fun enqueue(context: Context, item: LocalNotification, network: Boolean) {
        val request = OneTimeWorkRequestBuilder<BioVisionWorker>()
            .setId(UUID.fromString(item.id))
            .setInputData(workDataOf("entryId" to item.id)).addTag(TAG)
            .setConstraints(Constraints.Builder().apply {
                if (network) setRequiredNetworkType(NetworkType.CONNECTED)
            }.build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork("biovision_${item.id}", ExistingWorkPolicy.KEEP, request)
    }

    suspend fun delete(context: Context, id: String) = withContext(Dispatchers.IO) {
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        val item = history.get(id) ?: return@withContext
        // Remove first: workers must not publish a result after deletion.
        history.remove(id)
        if (item.kind != "discovery") {
            WorkManager.getInstance(context).cancelWorkById(UUID.fromString(id)).result.get()
            history.jobDirectory(id).deleteRecursively()
        }
        DeviceNotifications.cancel(context, id)
    }
}
