package br.edu.iffar.biovision.data.local.image

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import ai.onnxruntime.OnnxJavaType
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

data class ImageSpeciesPrediction(
    val scientificName: String,
    val confidence: Float,
    val inferenceMillis: Long
)

/**
 * Runs the BioVision image classifier entirely on the device using ONNX Runtime.
 * The ONNX model file is downloaded on-demand and stored in app's internal storage (files/models/).
 */
class ImageSpeciesRecognizer(private val context: Context) {
    private val environment: OrtEnvironment by lazy { OrtEnvironment.getEnvironment() }
    private val labels: List<String> by lazy(::loadLabels)
    
    @Volatile
    private var session: OrtSession? = null

    fun isModelInstalled(): Boolean {
        val folder = BioVisionStorage.modelsDir(context)
        val mainFile = File(folder, MODEL_FILE_NAME)
        if (mainFile.isFile && mainFile.length() > MINIMUM_MODEL_BYTES) return true
        val legacy = File(folder, LEGACY_MODEL_FILE_NAME)
        return legacy.isFile && legacy.length() > MINIMUM_MODEL_BYTES
    }

    private fun getSession(): OrtSession =
        session ?: synchronized(this) {
            session ?: createSession().also { session = it }
        }

    @Synchronized fun close() {
        session?.close()
        session = null
    }

    @Synchronized
    fun recognize(photoFile: File): ImageSpeciesPrediction {
        require(photoFile.isFile && photoFile.length() > 0) { "A foto capturada não está disponível." }
        val source = BitmapFactory.decodeFile(photoFile.absolutePath)
            ?: throw IOException("Não foi possível ler a foto capturada.")
        return try {
            recognize(source)
        } finally {
            source.recycle()
        }
    }

    @Synchronized
    fun recognize(source: Bitmap): ImageSpeciesPrediction {
        return recognizeTopK(source, 1).firstOrNull()
            ?: throw IllegalStateException("O modelo não retornou nenhuma previsão.")
    }

    @Synchronized
    fun recognizeTopK(source: Bitmap, k: Int = 5): List<ImageSpeciesPrediction> {
        val activeSession = getSession()
        val inputName = activeSession.inputNames.single()
        val input = createInput(source)

        val startedAt = System.nanoTime()
        val logits = OnnxTensor.createTensor(environment, input, INPUT_SHAPE).use { tensor ->
            activeSession.run(mapOf(inputName to tensor)).use { result ->
                @Suppress("UNCHECKED_CAST")
                (result[0].value as Array<FloatArray>)[0]
            }
        }
        check(logits.size == labels.size && logits.all { it.isFinite() }) {
            "Saida do modelo de imagens incompativel com o catalogo de especies."
        }
        val elapsedMillis = (System.nanoTime() - startedAt) / NANOS_PER_MILLISECOND
        val topPredictions = topKPredictions(logits, k)
        return topPredictions.mapNotNull { winner ->
            val label = labels.getOrNull(winner.index) ?: return@mapNotNull null
            ImageSpeciesPrediction(
                scientificName = label.replace('_', ' '),
                confidence = winner.confidence,
                inferenceMillis = elapsedMillis
            )
        }
    }

    private fun createSession(): OrtSession {
        val modelFile = getInstalledModelFile()
        val options = OrtSession.SessionOptions()
        options.setIntraOpNumThreads(2)
        return try {
            val created = environment.createSession(modelFile.absolutePath, options)
            try {
                check(created.inputNames.size == 1) { "Modelo de imagens com entradas incompativeis." }
                val info = created.inputInfo.values.single().info as? TensorInfo
                    ?: error("Entrada de imagens invalida.")
                check(info.type == OnnxJavaType.FLOAT && info.shape.size == 4 &&
                    (info.shape[0] == 1L || info.shape[0] < 0) &&
                    info.shape.drop(1) == INPUT_SHAPE.drop(1)) {
                    "Modelo de imagens incompativel: esperado float32 [1,3,384,384]."
                }
                val output = created.outputInfo.values.first().info as? TensorInfo
                    ?: error("Saida de imagens invalida.")
                check(output.type == OnnxJavaType.FLOAT && output.shape.size == 2 &&
                    output.shape[1] == labels.size.toLong()) {
                    "Modelo de imagens incompativel com os ${labels.size} rotulos locais."
                }
                created
            } catch (e: Exception) {
                created.close()
                throw e
            }
        } finally {
            options.close()
        }
    }

    private fun getInstalledModelFile(): File {
        val folder = BioVisionStorage.modelsDir(context)
        val mainFile = File(folder, MODEL_FILE_NAME)
        if (mainFile.isFile && mainFile.length() > MINIMUM_MODEL_BYTES) {
            return mainFile
        }
        val legacy = File(folder, LEGACY_MODEL_FILE_NAME)
        if (legacy.isFile && legacy.length() > MINIMUM_MODEL_BYTES) {
            return legacy
        }
        throw IllegalStateException("O modelo de IA de imagens ainda não foi baixado. Toque em 'Baixar' na seção IA's da tela inicial.")
    }

    private fun createInput(source: Bitmap): java.nio.FloatBuffer {
        val resized = Bitmap.createScaledBitmap(source, IMAGE_SIZE, IMAGE_SIZE, true)
        val pixels = IntArray(IMAGE_SIZE * IMAGE_SIZE)
        try {
            resized.getPixels(pixels, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE)
        } finally {
            if (resized !== source) {
                resized.recycle()
            }
        }

        val buffer = ByteBuffer
            .allocateDirect(pixels.size * CHANNELS * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        // ONNX expects NCHW, while Android exposes pixels in HWC/ARGB order.
        repeat(CHANNELS) { channel ->
            pixels.forEach { pixel ->
                val value = when (channel) {
                    0 -> Color.red(pixel)
                    1 -> Color.green(pixel)
                    else -> Color.blue(pixel)
                } / RGB_SCALE
                buffer.put((value - CHANNEL_MEAN[channel]) / CHANNEL_STD[channel])
            }
        }
        buffer.rewind()
        return buffer
    }

    private fun topPrediction(logits: FloatArray): IndexedConfidence =
        topKPredictions(logits, 1).first()

    private fun topKPredictions(logits: FloatArray, k: Int): List<IndexedConfidence> {
        require(logits.isNotEmpty()) { "O modelo não retornou nenhuma previsão." }
        val maxLogit = logits.maxOrNull() ?: throw IllegalStateException("Previsão inválida.")
        var normalizer = 0.0
        logits.forEach { normalizer += exp((it - maxLogit).toDouble()) }
        val sortedIndices = logits.indices
            .sortedByDescending { logits[it] }
            .take(k.coerceAtLeast(1))
        return sortedIndices.map { index ->
            IndexedConfidence(
                index = index,
                confidence = (exp((logits[index] - maxLogit).toDouble()) / normalizer).toFloat()
            )
        }
    }

    private fun loadLabels(): List<String> =
        context.assets.open(LABELS_ASSET_PATH).bufferedReader().use { reader ->
            val type = object : TypeToken<Map<String, String>>() {}.type
            val labelsByIndex: Map<String, String> = Gson().fromJson(reader, type)
            labelsByIndex.entries
                .sortedBy { it.key.toInt() }
                .map { it.value }
        }

    private data class IndexedConfidence(val index: Int, val confidence: Float)

    private companion object {
        const val LABELS_ASSET_PATH = "models/species/class_index_corrigido.json"
        const val MODEL_FILE_NAME = "biovision_species.onnx"
        const val LEGACY_MODEL_FILE_NAME = "biovision_species_v1.fp16.onnx"
        const val MINIMUM_MODEL_BYTES = 50_000_000L
        const val IMAGE_SIZE = 384
        const val CHANNELS = 3
        const val RGB_SCALE = 255f
        const val NANOS_PER_MILLISECOND = 1_000_000L
        val INPUT_SHAPE = longArrayOf(1, CHANNELS.toLong(), IMAGE_SIZE.toLong(), IMAGE_SIZE.toLong())
        val CHANNEL_MEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val CHANNEL_STD = floatArrayOf(0.229f, 0.224f, 0.225f)
    }
}
