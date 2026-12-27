package br.edu.iffar.biovision.data.local

import android.system.Os
import android.system.OsConstants
import android.os.Build
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.data.local.audio.BirdNetAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.channels.FileChannel

class RuntimeCompatibilityTest {
    @Test fun requestedPageSizeAndCameraNativeLibraryLoad() {
        val expected = InstrumentationRegistry.getArguments().getString("expectedPageSize")
        val actual = Os.sysconf(OsConstants._SC_PAGESIZE)
        if (expected != null) {
            assertEquals(expected.toLong(), actual)
        }
        if (Build.VERSION.SDK_INT >= 26) InstrumentationRegistry.getInstrumentation().addResults(
            Bundle().apply { putLong("memoryPageSize", actual) })
        System.loadLibrary("image_processing_util_jni")
    }

    @Test fun bundledBirdNetRunsWithCurrentInterpreter() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        BirdNetAssets.openModel(context).use { descriptor ->
            FileInputStream(descriptor.fileDescriptor).use { stream ->
                val model = stream.channel.map(FileChannel.MapMode.READ_ONLY,
                    descriptor.startOffset, descriptor.declaredLength)
                Interpreter(model, Interpreter.Options().setNumThreads(2)).use { interpreter ->
                    val inputSize = interpreter.getInputTensor(0).shape().last()
                    val outputSize = interpreter.getOutputTensor(0).shape().last()
                    assertEquals(BirdNetAssets.loadLabels(context).size, outputSize)
                    val output = Array(1) { FloatArray(outputSize) }
                    interpreter.run(arrayOf(FloatArray(inputSize)), output)
                    assertTrue(output[0].all { it.isFinite() })
                }
            }
        }
    }
}
