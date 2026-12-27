package br.edu.iffar.biovision.data.local.image

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.model.AiModel
import br.edu.iffar.biovision.data.local.model.ModelDownloadManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ImageModelSmokeTest {
    @Test fun installedImageModelRunsAndResolvesCatalog() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val recognizer = ImageSpeciesRecognizer(context)
        assumeTrue(recognizer.isModelInstalled())
        val bitmap = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.GRAY)
        try {
            // Synthetic input tests the model contract, not recognition accuracy.
            val prediction = recognizer.recognize(bitmap)
            assertTrue(prediction.confidence.isFinite())
            val repository = (context.applicationContext as BioVisionApplication).speciesRepository
            assertNotNull(repository.findByScientificName(prediction.scientificName))
            Log.i("ImageModelSmokeTest", "Inference and catalog lookup OK (${prediction.inferenceMillis} ms)")
        } finally { bitmap.recycle(); recognizer.close() }
    }

    @Test fun airCannotDownloadOrAliasImage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = ModelDownloadManager(context)
        assertNull(AiModel.AIR.downloadUrl)
        assertFalse(manager.isInstalled(AiModel.AIR))
        assertNull(manager.getModelFile(AiModel.AIR))
        assertEquals(listOf(AiModel.IMAGE, AiModel.VIDEO), AiModel.entries.filter { it.downloadUrl != null })
    }
}
