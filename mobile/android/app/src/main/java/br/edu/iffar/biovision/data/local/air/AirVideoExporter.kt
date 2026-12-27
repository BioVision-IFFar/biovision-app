package br.edu.iffar.biovision.data.local.air

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@androidx.annotation.OptIn(UnstableApi::class)
internal object AirVideoExporter {
    suspend fun export(context: Context, source: File, output: File, category: AirCategory,
                       frames: List<AirFrame>) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val overlay = object : BitmapOverlay() {
                private var bitmap: Bitmap? = null
                override fun configure(videoSize: Size) {
                    bitmap?.recycle()
                    bitmap = Bitmap.createBitmap(videoSize.width, videoSize.height, Bitmap.Config.ARGB_8888)
                }
                override fun getBitmap(presentationTimeUs: Long): Bitmap {
                    val image = checkNotNull(bitmap)
                    image.eraseColor(android.graphics.Color.TRANSPARENT)
                    AirAnnotations.draw(Canvas(image), category, boxesAt(frames, presentationTimeUs))
                    return image
                }
                override fun release() {
                    super.release()
                    bitmap?.recycle()
                    bitmap = null
                }
            }
            val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(source)))
                .setEffects(Effects(emptyList(), listOf(OverlayEffect(listOf(overlay)))))
                .build()
            val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exception: ExportException) {
                        if (continuation.isActive) continuation.resumeWithException(
                            IllegalStateException("Não foi possível gerar o vídeo com marcações.", exception))
                    }
                }).build()
            continuation.invokeOnCancellation {
                Handler(Looper.getMainLooper()).post { transformer.cancel(); output.delete() }
            }
            try { transformer.start(item, output.absolutePath) }
            catch (error: Exception) {
                transformer.cancel()
                if (continuation.isActive) continuation.resumeWithException(error)
            }
        }
    }
}
