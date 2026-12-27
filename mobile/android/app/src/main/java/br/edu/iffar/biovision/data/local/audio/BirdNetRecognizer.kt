package br.edu.iffar.biovision.data.local.audio

import br.edu.iffar.biovision.data.local.species.SpeciesRepository
import kotlinx.coroutines.flow.first
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp

data class BirdNetRecognition(
    val scientificName: String,
    val commonNames: String,
    val confidence: Int,
    val imageUrl: String? = null,
    /** Audio and camera events share the Models mural. */
    val sourceType: String? = "audio"
) {
    val displayName: String
        get() = commonNames.substringBefore(',').trim().ifBlank { scientificName }
}

class BirdNetRecognizer(
    private val context: android.content.Context,
    private val speciesRepository: SpeciesRepository
) : Closeable {
    private val interpreter: Interpreter by lazy { createInterpreter() }

    private val labels: List<String> by lazy { BirdNetAssets.loadLabels(context) }

    suspend fun recognize(samples: FloatArray): List<BirdNetRecognition> {
        val species = speciesRepository.allSpecies.first()
        val speciesByName = species.associateBy { normalize(it.scientificName) }
        val inputSize = interpreter.getInputTensor(0).shape().last()
        val input = FloatArray(inputSize)
        samples.copyInto(input, endIndex = minOf(samples.size, inputSize))

        val outputSize = interpreter.getOutputTensor(0).shape().last()
        val output = Array(1) { FloatArray(outputSize) }
        interpreter.run(arrayOf(input), output)

        return output[0].toList()
            .mapIndexedNotNull { index, logit ->
                val label = labels.getOrNull(index) ?: return@mapIndexedNotNull null
                val scientificName = label.substringBefore('_').trim()
                val databaseSpecies = speciesByName[normalize(scientificName)]
                    ?: return@mapIndexedNotNull null
                val probability = (1.0 / (1.0 + exp(-logit.toDouble())))
                    .toFloat()
                if (probability < 0.58f) return@mapIndexedNotNull null
                BirdNetRecognition(
                    scientificName = databaseSpecies.scientificName,
                    commonNames = databaseSpecies.nomes,
                    confidence = (probability * 100).toInt().coerceIn(0, 100),
                    imageUrl = databaseSpecies.imagem
                )
            }
            .sortedByDescending { it.confidence }
            .distinctBy { it.scientificName }
    }

    override fun close() {
        interpreter.close()
    }

    private fun createInterpreter(): Interpreter =
        BirdNetAssets.openModel(context).use { descriptor ->
            Interpreter(
                FileChannelMapper.map(descriptor),
                Interpreter.Options().setNumThreads(2)
            )
        }

    private fun normalize(value: String): String = value
        .replace('_', ' ')
        .trim()
        .lowercase()
        .replace(Regex("\\s+"), " ")

    private object FileChannelMapper {
        fun map(descriptor: android.content.res.AssetFileDescriptor): ByteBuffer {
            java.io.FileInputStream(descriptor.fileDescriptor).use { stream ->
                return stream.channel.map(
                    java.nio.channels.FileChannel.MapMode.READ_ONLY,
                    descriptor.startOffset,
                    descriptor.declaredLength
                ).order(ByteOrder.nativeOrder())
            }
        }
    }
}
