package br.edu.iffar.biovision.data.local.video

import ai.onnxruntime.*
import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import android.util.Log
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.image.ImageSpeciesRecognizer
import br.edu.iffar.biovision.data.local.species.SpeciesMedia
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import br.edu.iffar.biovision.ui.recognition.RecognizedSpeciesItem
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** YOLO locates animals; the BioVision classifier identifies each cropped species. */
class VideoSpeciesRecognizer(private val context: Context) {
    private val environment by lazy { OrtEnvironment.getEnvironment() }
    private val imageRecognizer by lazy { ImageSpeciesRecognizer(context) }
    @Volatile private var session: OrtSession? = null

    fun isModelInstalled(): Boolean = File(BioVisionStorage.modelsDir(context), MODEL_FILE_NAME)
        .let { it.isFile && it.length() > 50_000_000L }

    private fun getSession(): OrtSession = session ?: synchronized(this) {
        session ?: OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            environment.createSession(File(BioVisionStorage.modelsDir(context), MODEL_FILE_NAME).absolutePath, options)
        }.also { session = it }
    }

    suspend fun recognize(
        videoFile: File,
        onProgress: (suspend (currentFrame: Int, totalFrames: Int) -> Unit)? = null
    ): List<RecognizedSpeciesItem> {
        require(videoFile.isFile && videoFile.length() > 0) { "O arquivo de video nao esta disponivel." }
        check(isModelInstalled()) { "Baixe Reconhecer Videos na secao de IAs." }
        check(imageRecognizer.isModelInstalled()) {
            "Para identificar as especies no video, baixe tambem Reconhecer Imagens na secao de IAs. O YOLO detecta animais, mas nao identifica sozinho as especies."
        }
        val repository = (context.applicationContext as BioVisionApplication).speciesRepository
        val activeSession = getSession()
        val inputName = activeSession.inputNames.first()
        val info = activeSession.inputInfo.getValue(inputName).info as? TensorInfo
            ?: error("Entrada do modelo YOLO incompativel.")
        val shape = info.shape
        check(info.type == OnnxJavaType.FLOAT && shape.size == 4 &&
            (shape[0] == 1L || shape[0] < 0) && (shape[1] == 3L || shape[1] < 0)) {
            "Modelo YOLO incompativel. Use ONNX float32 NCHW, batch 1."
        }
        val height = if (shape[2] > 0) shape[2].toInt() else 640
        val width = if (shape[3] > 0) shape[3].toInt() else 640
        check(width in 32..1280 && height in 32..1280) { "Resolucao YOLO nao suportada: $width x $height." }

        val evidenceMap = mutableMapOf<String, SpeciesEvidence>()
        val retriever = MediaMetadataRetriever()
        var processed = 0
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceIn(1L, 30_000L) ?: error("Duracao do video indisponivel.")

            // Amostragem densa e uniforme para análise profunda (1 quadro a cada ~750ms, entre 10 e 20 quadros)
            val count = (durationMs / FRAME_INTERVAL_MS).toInt().coerceIn(MIN_FRAMES_SAMPLE, MAX_FRAMES_SAMPLE)

            for (index in 0 until count) {
                currentCoroutineContext().ensureActive()
                onProgress?.invoke(index + 1, count)

                val timeUs = durationMs * 1000 * (2 * index + 1) / (2 * count)
                val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST) ?: continue
                try {
                    val scale = min(width.toFloat() / frame.width, height.toFloat() / frame.height)
                    val padX = (width - frame.width * scale) / 2f
                    val padY = (height - frame.height * scale) / 2f
                    val input = createInput(frame, width, height, scale, padX, padY)
                    val boxes = OnnxTensor.createTensor(environment, input,
                        longArrayOf(1, 3, height.toLong(), width.toLong())).use { tensor ->
                        activeSession.run(mapOf(inputName to tensor)).use { output ->
                            @Suppress("UNCHECKED_CAST")
                            val values = output[0].value as? Array<Array<FloatArray>>
                                ?: error("Saida YOLO incompativel. Esperado tensor float32 tridimensional.")
                            check(values.size == 1) { "Batch de saida YOLO incompativel." }
                            YoloDetections.decode(values[0], YoloDetections.MIN_ANIMAL_SCORE)
                        }
                    }
                    processed++
                    Log.d(TAG, "Frame ${index + 1}/$count: ${boxes.size} animais detectados")

                    for (box in boxes.take(MAX_BOXES_PER_FRAME)) {
                        currentCoroutineContext().ensureActive()
                        val crop = extractCrop(frame, box, scale, padX, padY) ?: continue
                        val topPredictions = try {
                            imageRecognizer.recognizeTopK(crop, k = TOP_K_CANDIDATES)
                        } finally {
                            if (crop !== frame) crop.recycle()
                        }

                        val targetClass = if (box.classId == 14) "Aves" else "Mammalia"
                        var matchedCandidate: br.edu.iffar.biovision.data.local.image.ImageSpeciesPrediction? = null
                        var matchedSpecies: br.edu.iffar.biovision.data.local.species.SpeciesEntity? = null

                        for (candidate in topPredictions) {
                            val sp = repository.findByScientificName(candidate.scientificName) ?: continue
                            if (sp.classe.equals(targetClass, ignoreCase = true)) {
                                matchedCandidate = candidate
                                matchedSpecies = sp
                                break
                            }
                        }

                        if (matchedCandidate == null || matchedSpecies == null) continue
                        Log.d(TAG, "Frame ${index + 1} COCO ${box.classId} (${box.score}) -> ${matchedSpecies.scientificName} (${matchedCandidate.confidence})")

                        if (matchedCandidate.confidence < MIN_CROP_CONFIDENCE) continue

                        val evidence = evidenceMap.getOrPut(matchedSpecies.scientificName) {
                            SpeciesEvidence(
                                scientificName = matchedSpecies.scientificName,
                                commonNames = matchedSpecies.nomes,
                                speciesImageUrl = SpeciesMedia.imageUrl(matchedSpecies.imagem)
                            )
                        }
                        evidence.recordObservation(index, matchedCandidate.confidence)
                    }
                } finally {
                    frame.recycle()
                }
            }
        } finally {
            retriever.release()
        }
        if (processed == 0) throw IOException("Nenhum quadro valido pode ser extraido do video.")

        // Consenso temporal e seleção de múltiplas espécies
        val accepted = evidenceMap.values
            .filter { it.isAccepted() }
            .sortedByDescending { it.score }

        val finalResults = if (accepted.isNotEmpty()) {
            accepted.map { it.toItem() }.take(5)
        } else {
            // Fallback: se nenhuma espécie passou no critério estrito de persistência,
            // aceita a melhor observação única se tiver confiança razoável (>= 20%).
            evidenceMap.values
                .filter { it.maxConfidence >= MIN_CROP_CONFIDENCE }
                .maxByOrNull { it.score }
                ?.let { listOf(it.toItem()) }
                ?: emptyList()
        }

        check(finalResults.isNotEmpty()) {
            "Nao foi possivel identificar uma especie do catalogo neste video. Aproxime o animal e tente novamente."
        }
        return finalResults
    }

    private fun extractCrop(frame: Bitmap, box: YoloDetection, scale: Float, padX: Float, padY: Float): Bitmap? {
        val rawLeft = ((box.left - padX) / scale).roundToInt()
        val rawTop = ((box.top - padY) / scale).roundToInt()
        val rawRight = ((box.right - padX) / scale).roundToInt()
        val rawBottom = ((box.bottom - padY) / scale).roundToInt()

        val boxWidth = rawRight - rawLeft
        val boxHeight = rawBottom - rawTop
        if (boxWidth < MIN_CROP_DIMENSION || boxHeight < MIN_CROP_DIMENSION) return null

        val padW = (boxWidth * CROP_PADDING_RATIO).roundToInt()
        val padH = (boxHeight * CROP_PADDING_RATIO).roundToInt()
        val side = max(boxWidth + 2 * padW, boxHeight + 2 * padH)

        val centerX = (rawLeft + rawRight) / 2
        val centerY = (rawTop + rawBottom) / 2
        val halfSide = side / 2

        val left = (centerX - halfSide).coerceIn(0, frame.width - 1)
        val top = (centerY - halfSide).coerceIn(0, frame.height - 1)
        val right = (centerX + halfSide).coerceIn(left + 1, frame.width)
        val bottom = (centerY + halfSide).coerceIn(top + 1, frame.height)

        val width = right - left
        val height = bottom - top
        if (width < MIN_CROP_DIMENSION || height < MIN_CROP_DIMENSION) return null

        return Bitmap.createBitmap(frame, left, top, width, height)
    }

    private fun createInput(source: Bitmap, width: Int, height: Int, scale: Float, padX: Float, padY: Float): java.nio.FloatBuffer {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(width * height)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(114, 114, 114))
            canvas.drawBitmap(source, null, RectF(padX, padY, padX + source.width * scale,
                padY + source.height * scale), Paint(Paint.FILTER_BITMAP_FLAG))
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        } finally { bitmap.recycle() }
        val buffer = ByteBuffer.allocateDirect(pixels.size * 3 * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (channel in 0..2) for (pixel in pixels) {
            buffer.put(((pixel shr (16 - channel * 8)) and 255) / 255f)
        }
        buffer.rewind()
        return buffer
    }

    private class SpeciesEvidence(
        val scientificName: String,
        val commonNames: String,
        val speciesImageUrl: String?
    ) {
        val frames = mutableSetOf<Int>()
        var maxConfidence: Float = 0f
        var sumConfidence: Float = 0f
        var count: Int = 0

        fun recordObservation(frameIndex: Int, confidence: Float) {
            frames.add(frameIndex)
            count++
            sumConfidence += confidence
            if (confidence > maxConfidence) {
                maxConfidence = confidence
            }
        }

        val distinctFrames: Int get() = frames.size
        val averageConfidence: Float get() = if (count > 0) sumConfidence / count else 0f

        val score: Float
            get() = maxConfidence * 0.6f + (averageConfidence * min(2.0f, 1f + (distinctFrames - 1) * 0.25f)).coerceAtMost(1f) * 0.4f

        fun isAccepted(): Boolean {
            return if (distinctFrames >= 2) {
                maxConfidence >= 0.22f
            } else {
                maxConfidence >= 0.35f
            }
        }

        fun toItem(): RecognizedSpeciesItem = RecognizedSpeciesItem(
            scientificName = scientificName,
            commonNames = commonNames,
            speciesImageUrl = speciesImageUrl,
            confidence = maxConfidence
        )
    }

    companion object {
        const val MODEL_FILE_NAME = "yolo11x.onnx"
        private const val TAG = "VideoSpeciesRecognizer"
        private const val MIN_CROP_DIMENSION = 36
        private const val CROP_PADDING_RATIO = 0.12f
        private const val MAX_BOXES_PER_FRAME = 4
        private const val TOP_K_CANDIDATES = 5
        private const val MIN_CROP_CONFIDENCE = 0.20f
        private const val MIN_FRAMES_SAMPLE = 10
        private const val MAX_FRAMES_SAMPLE = 20
        private const val FRAME_INTERVAL_MS = 750L
    }

    fun close() {
        session?.close()
        session = null
        imageRecognizer.close()
    }
}
