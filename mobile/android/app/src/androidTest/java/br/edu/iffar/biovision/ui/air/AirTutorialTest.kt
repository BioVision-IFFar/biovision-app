package br.edu.iffar.biovision.ui.air

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.ui.home.HomeViewModel
import br.edu.iffar.biovision.ui.main.MainScreen
import org.junit.*
import java.io.File

class AirTutorialTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val prefs get() = context.getSharedPreferences("biovision_local_user", 0)
    private var originalSeen = false
    private var originallyPresent = false
    private val generation = mutableIntStateOf(0)

    @Before fun resetTutorial() {
        originallyPresent = prefs.contains("air_tutorial_seen")
        originalSeen = LocalUserSettings(context).hasSeenAirTutorial()
        prefs.edit().remove("air_tutorial_seen").commit()
    }

    @After fun restoreTutorial() {
        val editor = prefs.edit()
        if (originallyPresent) editor.putBoolean("air_tutorial_seen", originalSeen) else editor.remove("air_tutorial_seen")
        editor.commit()
    }

    @Test fun firstEntryExplainsTheModelAndCompletingPersistsAcrossFreshScreens() {
        mount()
        enterAir()
        compose.onNodeWithText("Conheça o BioVision AIR").assertIsDisplayed()
        compose.onNodeWithText("Escolha o que contar").assertIsDisplayed()
        Assert.assertFalse(LocalUserSettings(context).hasSeenAirTutorial())
        compose.onNodeWithText("Próximo").performClick()
        compose.onNodeWithText("Feito com YOLO11n").assertIsDisplayed()
        compose.onNodeWithText("treinado no conjunto COCO", substring = true).assertExists()
        compose.onNodeWithText("A contagem é uma estimativa", substring = true).performScrollTo().assertIsDisplayed()
        screenshot("air-tutorial-model.png")
        compose.onNodeWithText("Próximo").performClick()
        compose.onNodeWithText("Guarde sua análise").assertIsDisplayed()
        compose.onNodeWithText("Começar").performClick()
        compose.onNodeWithText("Conheça o BioVision AIR").assertDoesNotExist()
        Assert.assertTrue(LocalUserSettings(context).hasSeenAirTutorial())
        compose.runOnIdle { generation.intValue++ }
        enterAir()
        compose.onNodeWithText("Reconhecer Espécies").assertIsDisplayed()
        compose.onNodeWithText("Conheça o BioVision AIR").assertDoesNotExist()
    }

    @Test fun closingCountsAsSeenWithoutOpeningTheCamera() {
        mount()
        enterAir()
        compose.onNodeWithContentDescription("Fechar tutorial").performClick()
        compose.onNodeWithText("Conheça o BioVision AIR").assertDoesNotExist()
        Assert.assertTrue(LocalUserSettings(context).hasSeenAirTutorial())
        compose.onNodeWithText("O que você quer contar?").assertDoesNotExist()
        compose.onNodeWithTag("models-primary-action").performClick()
        compose.onNodeWithText("O que você quer contar?").assertIsDisplayed()
    }

    @Test fun compactScreenWithLargerTextKeepsNavigationAndScrollableContent() {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                MaterialTheme { Box(Modifier.width(320.dp).fillMaxHeight()) { AirTutorialSheet({}, {}) } }
            }
        }
        compose.onNodeWithText("Próximo").assertIsDisplayed().performClick()
        compose.onNodeWithText("A contagem é uma estimativa", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Próximo").assertIsDisplayed()
        compose.onNodeWithContentDescription("Etapa anterior").assertIsDisplayed().performClick()
        compose.onNodeWithText("Escolha o que contar").assertIsDisplayed()
    }

    private fun mount() {
        compose.setContent {
            key(generation.intValue) {
                MaterialTheme {
                    val nav = rememberNavController()
                    NavHost(nav, startDestination = "test-home") {
                        composable("test-home") {
                            val home: HomeViewModel = viewModel()
                            MainScreen(nav, home)
                        }
                    }
                }
            }
        }
    }

    private fun enterAir() {
        compose.onNodeWithText("Modelos").performClick()
        compose.mainClock.advanceTimeBy(1200)
        compose.onNodeWithTag("models-content").performScrollToNode(hasText("Ver todas as espécies"))
        compose.onNodeWithTag("models-mode-toggle").performClick()
        compose.mainClock.advanceTimeBy(1500)
        compose.waitForIdle()
    }

    private fun screenshot(name: String) {
        val image = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val file = File(context.getExternalFilesDir(null), "air-tests/$name")
        file.parentFile?.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
    }
}
