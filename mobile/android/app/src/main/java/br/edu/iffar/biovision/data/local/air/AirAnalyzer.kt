package br.edu.iffar.biovision.data.local.air

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

internal class AirAnalyzer(private val context: Context) {
    suspend fun analyze(source: File, isVideo: Boolean, category: AirCategory,
                        outputDirectory: File? = null,
                        progress: (Float, String) -> Unit): AirAnalysis = withContext(Dispatchers.Default) {
        val directory = (outputDirectory ?: File(context.cacheDir, "air/${UUID.randomUUID()}")).apply { mkdirs() }
        try {
            AirDetector(context).use { detector ->
                if (!isVideo) {
                    val image = readPhoto(source)
                    try {
                        progress(0.3f, "Contando ${category.label.lowercase()}…")
                        val boxes = detector.detect(image, category)
                        currentCoroutineContext().ensureActive()
                        writeResult(image, boxes, category, boxes.size, false, directory)
                    } finally { image.recycle() }
                } else {
                    val retriever = MediaMetadataRetriever()
                    var best: Bitmap? = null
                    var bestBoxes = emptyList<AirBox>()
                    val frames = mutableListOf<AirFrame>()
                    val tracker = AirTracker()
                    try {
                        retriever.setDataSource(source.absolutePath)
                        val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                            ?: error("Não foi possível ler a duração do vídeo.")
                        require(duration in 1..AirLimits.MAX_VIDEO_DURATION_MS) { "Selecione um vídeo de até 30 segundos." }
                        val times = (0L until duration * 1000 step 200_000L).toList()
                        for ((index, time) in times.withIndex()) {
                            currentCoroutineContext().ensureActive()
                            progress((index + 1).toFloat() / times.size * 0.85f, "Contando ${category.label.lowercase()}…")
                            val frame = if (Build.VERSION.SDK_INT >= 27)
                                retriever.getScaledFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST, 960, 960)
                            else retriever.getFrameAtTime(time, MediaMetadataRetriever.OPTION_CLOSEST)
                            if (frame != null) {
                                try {
                                    val boxes = tracker.update(time, detector.detect(frame, category))
                                    frames.add(AirFrame(time, boxes))
                                    if (best == null || boxes.size > bestBoxes.size ||
                                        (boxes.size == bestBoxes.size && boxes.sumOf { it.score.toDouble() } > bestBoxes.sumOf { it.score.toDouble() })) {
                                        best?.recycle()
                                        best = frame.copy(Bitmap.Config.ARGB_8888, true)
                                        bestBoxes = boxes
                                    }
                                } finally { frame.recycle() }
                            } else {
                                tracker.update(time, emptyList())
                                frames.add(AirFrame(time, emptyList()))
                            }
                        }
                        val image = best ?: error("Não foi possível extrair quadros deste vídeo.")
                        val result = writeResult(image, bestBoxes, category, tracker.count, true, directory)
                        progress(0.9f, "Preparando vídeo com marcações…")
                        val output = File(directory, "contagem.mp4")
                        AirVideoExporter.export(context, source, output, category, frames)
                        result.copy(annotatedVideo = output)
                    } finally {
                        best?.recycle()
                        retriever.release()
                    }
                }
            }
        } catch (error: Throwable) {
            directory.listFiles()?.forEach { it.delete() }
            directory.delete()
            throw error
        }
    }

    private fun writeResult(image: Bitmap, boxes: List<AirBox>, category: AirCategory, count: Int,
                            isVideo: Boolean, directory: File): AirAnalysis {
        val crop = boxes.maxByOrNull { it.score }?.let { box ->
            val left = (box.left * image.width).roundToInt().coerceIn(0, image.width - 1)
            val top = (box.top * image.height).roundToInt().coerceIn(0, image.height - 1)
            val right = (box.right * image.width).roundToInt().coerceIn(left + 1, image.width)
            val bottom = (box.bottom * image.height).roundToInt().coerceIn(top + 1, image.height)
            val thumbnail = Bitmap.createBitmap(image, left, top, right - left, bottom - top)
            try { File(directory, "recorte.jpg").also { saveBitmap(thumbnail, it) } }
            finally { if (thumbnail !== image) thumbnail.recycle() }
        }
        val annotated = image.copy(Bitmap.Config.ARGB_8888, true)
        val photo = File(directory, "contagem.jpg")
        try {
            AirAnnotations.draw(Canvas(annotated), category, boxes)
            saveBitmap(annotated, photo)
        } finally { annotated.recycle() }
        return AirAnalysis(AirCount(category.label, count, ((boxes.maxOfOrNull { it.score } ?: 0f) * 100).roundToInt(), isVideo), photo, crop)
    }

    private fun saveBitmap(bitmap: Bitmap, file: File) {
        file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
    }

    private fun readPhoto(file: File): Bitmap {
        val dimensions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, dimensions)
        var sample = 1
        while (maxOf(dimensions.outWidth, dimensions.outHeight) / sample > 2560) sample *= 2
        val image = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Não foi possível abrir esta foto.")
        val exif = ExifInterface(file)
        val matrix = Matrix().apply {
            if (exif.isFlipped) postScale(-1f, 1f)
            postRotate(exif.rotationDegrees.toFloat())
        }
        val rotated = Bitmap.createBitmap(image, 0, 0, image.width, image.height, matrix, true)
        if (rotated !== image) image.recycle()
        return rotated
    }
}
