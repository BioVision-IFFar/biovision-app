package br.edu.iffar.biovision.data.local.video

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.TensorInfo
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.data.local.storage.BioVisionStorage
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.Assert.assertTrue
import java.io.File
import java.nio.FloatBuffer

class VideoModelSmokeTest {
    @Test fun installedModelAndOptionalClip() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val modelName = InstrumentationRegistry.getArguments().getString("modelName")
            ?: VideoSpeciesRecognizer.MODEL_FILE_NAME
        val model = File(BioVisionStorage.modelsDir(context), modelName)
        assumeTrue("Requires downloaded YOLO model", model.isFile)
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            OrtEnvironment.getEnvironment().createSession(model.absolutePath, options).use { session ->
                Log.i("VideoModelSmokeTest", "Inputs: ${session.inputInfo}; outputs: ${session.outputInfo}")
                Log.i("VideoModelSmokeTest", "Metadata: ${session.metadata.customMetadata}")
                val inputName = session.inputNames.single()
                val inputShape = (session.inputInfo.getValue(inputName).info as TensorInfo).shape
                    .mapIndexed { index, size -> if (size > 0) size else if (index == 0) 1L else 640L }
                    .toLongArray()
                val values = FloatBuffer.allocate(inputShape.fold(1L) { a, b -> a * b }.toInt())
                OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), values, inputShape).use { tensor ->
                    session.run(mapOf(inputName to tensor)).use { result ->
                        assertTrue(result.size() > 0)
                        val output = result[0] as OnnxTensor
                        val floats = requireNotNull(output.floatBuffer)
                        assertTrue(floats.remaining() > 0)
                        while (floats.hasRemaining()) assertTrue(floats.get().isFinite())
                    }
                }
            }
        }
        val clip = InstrumentationRegistry.getArguments().getString("videoClip")
        if (clip != null) {
            val results = VideoSpeciesRecognizer(context).recognize(File(context.cacheDir, clip))
            Log.i("VideoModelSmokeTest", "Species: $results")
        }
    }
}
