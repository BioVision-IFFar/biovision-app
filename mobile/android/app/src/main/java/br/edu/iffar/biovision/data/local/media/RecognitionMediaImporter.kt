package br.edu.iffar.biovision.data.local.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class ImportedRecognitionMedia(val file: File, val isVideo: Boolean)

object RecognitionMediaImporter {
    const val MAX_VIDEO_DURATION_MS = 15_000L

    suspend fun import(context: Context, uri: Uri,
                       maxVideoDurationMs: Long = MAX_VIDEO_DURATION_MS,
                       sharedMimeType: String? = null): ImportedRecognitionMedia = withContext(Dispatchers.IO) {
        require(maxVideoDurationMs > 0)
        val resolver = context.contentResolver
        val mimeType = resolver.getType(uri)?.takeIf { it.startsWith("image/") || it.startsWith("video/") }
            ?: sharedMimeType
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                MimeTypeMap.getFileExtensionFromUrl(uri.toString()).lowercase()
            )
        val isVideo = mimeType?.startsWith("video/") == true
        require(isVideo || mimeType?.startsWith("image/") == true) {
            "Escolha uma foto ou um vídeo."
        }
        val directory = File(context.cacheDir, "selected_media").apply { mkdirs() }
        val extension = mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
            ?: if (isVideo) "mp4" else "jpg"
        val destination = File.createTempFile("selected_", ".$extension", directory)
        try {
            val input = resolver.openInputStream(uri) ?: error("Não foi possível abrir este arquivo.")
            input.use { source -> destination.outputStream().use { source.copyTo(it) } }
            ensureActive()
            require(destination.length() > 0L) { "O arquivo selecionado está vazio." }
            if (isVideo) validateVideo(destination, maxVideoDurationMs)
            ImportedRecognitionMedia(destination, isVideo)
        } catch (error: Exception) {
            destination.delete()
            throw error
        }
    }

    private fun validateVideo(file: File, maxVideoDurationMs: Long) {
        val retriever = MediaMetadataRetriever()
        try {
            try {
                retriever.setDataSource(file.absolutePath)
            } catch (error: RuntimeException) {
                throw IllegalArgumentException("Não foi possível ler este vídeo. Escolha outro arquivo.", error)
            }
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            require(duration != null && duration > 0L) { "Não foi possível verificar a duração deste vídeo." }
            require(duration <= maxVideoDurationMs) { "Selecione um vídeo de até ${maxVideoDurationMs / 1000} segundos." }
            require(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes") {
                "O arquivo selecionado não contém vídeo."
            }
        } finally {
            retriever.release()
        }
    }
}
