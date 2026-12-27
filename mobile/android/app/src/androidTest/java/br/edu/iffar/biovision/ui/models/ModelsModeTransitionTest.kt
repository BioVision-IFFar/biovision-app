package br.edu.iffar.biovision.ui.models

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso
import br.edu.iffar.biovision.ui.home.HomeViewModel
import br.edu.iffar.biovision.ui.main.MainScreen
import br.edu.iffar.biovision.data.local.LocalUserSettings
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.After
import java.io.File

class ModelsModeTransitionTest {
    @get:Rule val compose = createComposeRule()
    private var originalTutorialSeen = false
    @Before fun skipFirstUseTutorial() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        originalTutorialSeen = LocalUserSettings(context).hasSeenAirTutorial()
        LocalUserSettings(context).markAirTutorialSeen()
    }
    @After fun restoreTutorialSetting() {
        InstrumentationRegistry.getInstrumentation().targetContext.getSharedPreferences("biovision_local_user", 0)
            .edit().putBoolean("air_tutorial_seen", originalTutorialSeen).commit()
    }

    @Test fun revealChangesOnlyTheModeAndReturnsToTheOriginalControls() = checkTransition(360, 1f)

    @Test fun compactScreenAndLargerTextKeepTheSameButtonPositions() = checkTransition(320, 1.25f)

    @Test fun secondCircleRemovesTheTintWithoutFadingTheRemainingColor() {
        val clearing = mutableFloatStateOf(0f)
        val background = Color(0xFF121411)
        compose.setContent {
            Box(Modifier.fillMaxSize().background(background)) {
                ModeCircularReveal(Offset(120f, 300f), ModelsMode.Air.navigationColor,
                    progress = { 1f }, clearingProgress = { clearing.floatValue })
            }
        }
        val overlay = compose.onNodeWithTag("models-mode-reveal")
        var pixels = overlay.captureToImage().toPixelMap()
        assertEquals(ModelsMode.Air.navigationColor, pixels[120, 300])
        compose.runOnIdle { clearing.floatValue = 0.25f }
        pixels = overlay.captureToImage().toPixelMap()
        assertEquals(background, pixels[120, 300])
        assertEquals(ModelsMode.Air.navigationColor, pixels[pixels.width - 2, pixels.height - 2])
        screenshot("clearing-ring.png")
        compose.runOnIdle { clearing.floatValue = 1f }
        pixels = overlay.captureToImage().toPixelMap()
        assertEquals(background, pixels[120, 300])
        assertEquals(background, pixels[pixels.width - 2, pixels.height - 2])
    }

    private fun checkTransition(width: Int, fontScale: Float) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                MaterialTheme {
                    Box(Modifier.width(width.dp).fillMaxHeight()) {
                        val nav = rememberNavController()
                        NavHost(nav, startDestination = "mode-test") {
                            composable("mode-test") {
                                val home: HomeViewModel = viewModel()
                                MainScreen(nav, home)
                            }
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Modelos").performClick()
        settle()
        compose.onNodeWithTag("models-content").performScrollToNode(hasText("Ver todas as espécies"))
        compose.onNodeWithTag("models-content").performTouchInput { swipeUp() }
        compose.onNodeWithText("BioVision AIR").assertIsDisplayed()
        compose.onNodeWithText("Áudio").assertIsDisplayed()
        compose.onNodeWithText("Foto e Vídeo").assertIsDisplayed()
        val tags = listOf("models-mode-toggle", "models-primary-action", "models-media-action", "quick-recognition")
        val bounds = tags.associateWith { compose.onNodeWithTag(it).getUnclippedBoundsInRoot() }
        val actions = tags.take(3).map { bounds.getValue(it) }
        actions.forEach { assertEquals(80.dp, it.right - it.left) }
        val gap = ((width - 64 - 3 * 80) / 2f).dp
        assertEquals(gap.value, (actions[1].left - actions[0].right).value, 0.5f)
        assertEquals(gap.value, (actions[2].left - actions[1].right).value, 0.5f)
        val savedBounds = compose.onNodeWithText("Consultar salvo").getUnclippedBoundsInRoot()
        val galleryBounds = compose.onNodeWithText("Ver todas as espécies").getUnclippedBoundsInRoot()
        assertAccent(blue = false)
        screenshot("recognition-$width.png")

        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("models-mode-toggle").performClick()
        compose.mainClock.advanceTimeBy(240)
        compose.onNodeWithTag("models-mode-reveal").assertExists()
        screenshot("reveal-$width.png", settleFirst = false)
        compose.mainClock.advanceTimeBy(420)
        val ring = compose.onNodeWithTag("models-mode-reveal").captureToImage().toPixelMap()
        val toggle = compose.onNodeWithTag("models-mode-toggle").fetchSemanticsNode().boundsInRoot.center
        assertTrue("The second circle should expose the controls", ring[toggle.x.toInt(), toggle.y.toInt()].blue < 0.7f)
        assertEquals(ModelsMode.Air.navigationColor, ring[ring.width - 2, 2])
        screenshot("clearing-$width.png", settleFirst = false)
        compose.mainClock.advanceTimeBy(600)
        compose.mainClock.autoAdvance = true
        settle()
        compose.onNodeWithTag("models-mode-reveal").assertDoesNotExist()
        compose.onNodeWithText("Reconhecer Espécies").assertIsDisplayed()
        compose.onNodeWithText("Gravar/Foto").assertIsDisplayed()
        compose.onNodeWithText("Importar arquivo").assertIsDisplayed()
        for (label in listOf("Reconhecer Espécies", "Gravar/Foto", "Importar arquivo")) {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(label).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertFalse("$label must fit without clipping", layouts.single().hasVisualOverflow)
        }
        tags.forEach { assertEquals(bounds[it], compose.onNodeWithTag(it).getUnclippedBoundsInRoot()) }
        assertEquals(savedBounds, compose.onNodeWithText("Consultar salvo").getUnclippedBoundsInRoot())
        assertEquals(galleryBounds, compose.onNodeWithText("Ver todas as espécies").getUnclippedBoundsInRoot())
        assertAccent(blue = true)
        screenshot("air-$width.png")

        // Every AIR entry asks for a single category, never launching species recognition.
        for (tag in listOf("models-primary-action", "models-media-action", "quick-recognition")) {
            compose.onNodeWithTag(tag).performClick()
            compose.onNodeWithText("O que você quer contar?").assertIsDisplayed()
            compose.onNodeWithText("Humanos").assertIsDisplayed()
            compose.onNodeWithText("Bovinos").assertIsDisplayed()
            compose.onNodeWithText("Equinos").assertIsDisplayed()
            compose.onNodeWithTag("air-continue").assertIsNotEnabled()
            compose.onNodeWithTag("air-category-Cattle").performClick()
            compose.onNodeWithTag("air-continue").assertIsEnabled()
            screenshot("air-category-$width.png")
            Espresso.pressBack()
            settle()
        }
        compose.onNodeWithText("Adicionar reconhecimento").assertDoesNotExist()
        compose.onNodeWithText("Consultar salvo").performClick()
        compose.onNodeWithText("Mídias").assertIsDisplayed()
        compose.onNodeWithText("Consultar Salvo").assertIsDisplayed()
        Espresso.pressBack()
        settle()

        compose.onNodeWithText("Inicial").performClick()
        settle()
        compose.onNodeWithText("Modelos").performClick()
        settle()
        compose.onNodeWithTag("models-content").performScrollToNode(hasText("Ver todas as espécies"))
        compose.onNodeWithText("Reconhecer Espécies").assertIsDisplayed()
        compose.onNodeWithTag("models-mode-toggle").performClick()
        settle()
        compose.onNodeWithText("BioVision AIR").assertIsDisplayed()
        compose.onNodeWithText("Áudio").assertIsDisplayed()
        compose.onNodeWithText("Foto e Vídeo").assertIsDisplayed()
        assertAccent(blue = false)
        compose.onNodeWithTag("models-media-action").performClick()
        compose.onNodeWithText("Adicionar reconhecimento").assertIsDisplayed()
        compose.onNodeWithText("Escolher arquivo").assertIsDisplayed()
    }

    private fun settle() {
        compose.mainClock.advanceTimeBy(1200)
        compose.waitForIdle()
    }

    private fun assertAccent(blue: Boolean) {
        for (tag in listOf("models-primary-action", "quick-recognition")) {
            val image = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            val color = image[image.width / 2, image.height / 5]
            if (blue) assertTrue("$tag should be blue", color.blue > color.green && color.blue > color.red)
            else assertTrue("$tag should be green", color.green > color.blue && color.green > color.red)
        }
    }

    private fun screenshot(name: String, settleFirst: Boolean = true) {
        if (settleFirst) settle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val bitmap = instrumentation.uiAutomation.takeScreenshot()
        try {
            val directory = File(instrumentation.targetContext.cacheDir, "mode-transition-tests").apply { mkdirs() }
            File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
    }
}
