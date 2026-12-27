package br.edu.iffar.biovision.ui.recognition

import android.graphics.Bitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class RecognitionLoadingScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cameraIdLoadingUsesTheWhiteLogo() = checkLogo(RecognitionPresentation.FullScreen)

    @Test fun quickRecognitionLoadingUsesTheWhiteLogo() = checkLogo(RecognitionPresentation.BottomWidget)

    private fun checkLogo(presentation: RecognitionPresentation) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photo = File.createTempFile("loading_logo_test_", ".jpg", context.cacheDir)
        try {
            context.resources.openRawResource(R.drawable.welcome_toucan).use { input ->
                photo.outputStream().use { input.copyTo(it) }
            }
            compose.setContent {
                FastSpeciesRecognitionOverlay(
                    state = FastImageRecognitionState.Loading(photo),
                    onDismiss = {}, onSave = {}, onRetry = {}, onOpenSpecies = {},
                    presentation = presentation
                )
            }
            compose.mainClock.advanceTimeBy(1_000)
            compose.waitForIdle()
            val logo = compose.onNodeWithContentDescription("BioVision").assertIsDisplayed()
            val pixels = logo.captureToImage().toPixelMap()
            var white = 0
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                val color = pixels[x, y]
                if (color.red > 0.85f && color.green > 0.85f && color.blue > 0.85f) white++
            }
            assertTrue("The loading logo should be white, not black", white > pixels.width * pixels.height / 10)
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            try {
                File(context.cacheDir, "loading-logo-${presentation.name}.png").outputStream().use {
                    screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            } finally { screenshot.recycle() }
        } finally { photo.delete() }
    }
}
