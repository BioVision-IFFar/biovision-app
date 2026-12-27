package br.edu.iffar.biovision.ui.air

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.data.local.air.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class AirResultScreenTest {
    @get:Rule val compose = createComposeRule()
    @Test fun loadingUsesSharedLogoAndBackgroundActionForPhotosAndVideos() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photo = File(context.getExternalFilesDir(null), "air-tests/cow.jpg")
        val state = mutableStateOf<AirState>(AirState.Loading(0f, "Preparando", photo, false))
        var background = false
        compose.setContent {
            MaterialTheme { AirResultOverlay(state.value, {}, {}, {}, onBackground = {
                background = true
                state.value = AirState.Idle
            }) }
        }
        compose.onNodeWithContentDescription("BioVision").assertIsDisplayed()
        compose.waitUntil(10_000) {
            val pixels = compose.onNodeWithContentDescription("Foto capturada").captureToImage().toPixelMap()
            listOf(0.1f, 0.2f, 0.3f).any { y ->
                listOf(0.1f, 0.5f, 0.9f).any { x ->
                    val colour = pixels[(pixels.width * x).toInt(), (pixels.height * y).toInt()]
                    colour.red + colour.green + colour.blue > 0.3f
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(context.getExternalFilesDir(null), "air-tests/carregamento.png").outputStream().use {
            screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        screenshot.recycle()
        compose.onNodeWithText("Continuar em segundo plano").assertIsDisplayed().performClick()
        assertTrue(background)
        compose.onNodeWithContentDescription("BioVision").assertDoesNotExist()
        compose.runOnIdle { state.value = AirState.Loading(0f, "Preparando", photo, true) }
        compose.onNodeWithText("Continuar em segundo plano").assertIsDisplayed()
    }
    @Test fun actualCountAndCropAppearWithSaveAndDownloadControls() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val fixture = File(context.getExternalFilesDir(null), "air-tests/cow.jpg")
        val result = AirAnalyzer(context).analyze(fixture, false, AirCategory.Cattle) { _, _ -> }
        var saved = false
        var downloaded = false
        try {
            compose.setContent {
                MaterialTheme { AirResultOverlay(AirState.Result(result), {}, { saved = true }, { downloaded = true }) }
            }
            compose.onNodeWithText("Contagem de espécimes").assertIsDisplayed()
            compose.onNodeWithText("${result.summary.count}x").assertIsDisplayed()
            compose.onNodeWithContentDescription("Recorte do espécime detectado").assertIsDisplayed()
            for (description in listOf("Foto com marcações de contagem", "Recorte do espécime detectado")) {
                compose.waitUntil(10_000) {
                    val pixels = compose.onNodeWithContentDescription(description).captureToImage().toPixelMap()
                    val centre = pixels[pixels.width / 2, pixels.height / 2]
                    centre.red > 0.05f || centre.green > 0.05f || centre.blue > 0.05f
                }
            }
            compose.mainClock.advanceTimeBy(1000)
            compose.waitForIdle()
            val image = instrumentation.uiAutomation.takeScreenshot()
            try {
                File(context.getExternalFilesDir(null), "air-tests/resultado.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally { image.recycle() }
            compose.onNodeWithText("Salvar foto").performClick()
            assertTrue(saved)
            compose.onNodeWithContentDescription("Mais opções").performClick()
            compose.onNodeWithText("Baixar com marcações").performClick()
            assertTrue(downloaded)
        } finally { result.annotatedPhoto.parentFile?.deleteRecursively() }
    }
}
