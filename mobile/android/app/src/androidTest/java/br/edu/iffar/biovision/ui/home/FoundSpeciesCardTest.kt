package br.edu.iffar.biovision.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.R
import br.edu.iffar.biovision.data.local.recognition.FoundSpecies
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import kotlin.math.abs

class FoundSpeciesCardTest {
    @get:Rule val compose = createComposeRule()

    private fun discovery(id: String, name: String, source: String, date: Long, photo: File? = null) =
        FoundSpecies(id, name, name, null, photo, null, date, source)

    @Test fun latestThreeCanBeSwipedWithoutIndicatorsAndOpenTheCorrectDetails() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val photo = File.createTempFile("home-album-", ".jpg", context.cacheDir)
        try {
            context.resources.openRawResource(R.drawable.welcome_toucan).use { input ->
                photo.outputStream().use { input.copyTo(it) }
            }
            var opened: String? = null
            val items = listOf(
                discovery("old", "Old species", "image", 1),
                discovery("audio", "Turdus rufiventris", "audio", 20),
                discovery("photo", "Ramphastos toco", "image", 30, photo),
                discovery("video", "Ara ararauna", "video", 10)
            )
            compose.setContent {
                Column(Modifier.fillMaxSize().background(Color(0xFF121411)).statusBarsPadding()) {
                    FoundSpeciesCard(items, onSpeciesClick = { opened = it })
                }
            }
            compose.onNodeWithText("Últimas descobertas").assertIsDisplayed()
            compose.onNodeWithText("Seus registros mais recentes").assertDoesNotExist()
            compose.onNodeWithText("Ramphastos toco").assertIsDisplayed()
            compose.onNodeWithContentDescription("Reconhecida por câmera").assertIsDisplayed()
            compose.onNodeWithContentDescription("Descoberta 1 de 3").assertDoesNotExist()
            compose.onNodeWithContentDescription("Descoberta 2 de 3").assertDoesNotExist()
            compose.onNodeWithContentDescription("Descoberta 3 de 3").assertDoesNotExist()
            compose.onNodeWithTag("discovery-photo-photo").assertHeightIsEqualTo(288.dp)
            compose.waitUntil(timeoutMillis = 10000) {
                val pixels = compose.onNodeWithTag("discovery-photo-photo").captureToImage().toPixelMap()
                (1..8).any { index ->
                    val color = pixels[pixels.width / 2, pixels.height * index / 10]
                    abs(color.red - color.green) + abs(color.green - color.blue) > 0.25f
                }
            }
            screenshot("home-album-photo.png")
            compose.onNodeWithText("Ramphastos toco").performClick()
            compose.runOnIdle { assertEquals("Ramphastos toco", opened) }
            compose.onNodeWithTag("latest-discoveries-pager").performTouchInput { swipeLeft() }
            compose.onNodeWithText("Turdus rufiventris").assertIsDisplayed()
            compose.onNodeWithContentDescription("Reconhecida por áudio").assertIsDisplayed()
            screenshot("home-album-missing-image.png")
            compose.onNodeWithTag("latest-discoveries-pager").performTouchInput { swipeLeft() }
            compose.onNodeWithText("Ara ararauna").assertIsDisplayed().performClick()
            compose.onNodeWithContentDescription("Reconhecida por vídeo").assertIsDisplayed()
            compose.runOnIdle { assertEquals("Ara ararauna", opened) }
            compose.onNodeWithTag("latest-discoveries-pager").performTouchInput { swipeRight() }
            compose.onNodeWithText("Turdus rufiventris").assertIsDisplayed()
            compose.onNodeWithText("Old species").assertDoesNotExist()
        } finally {
            photo.delete()
        }
    }

    @Test fun emptyHistoryDoesNotInventPagesOrDiscoveries() {
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF121411)).statusBarsPadding()) {
                FoundSpeciesCard(emptyList(), onSpeciesClick = { fail("Empty album must not navigate") })
            }
        }
        compose.onNodeWithText("Nenhuma descoberta ainda").assertIsDisplayed()
        compose.onNodeWithTag("latest-discoveries-pager").assertDoesNotExist()
        screenshot("home-album-empty.png")
    }

    @Test fun newDiscoveriesResetTheAlbumAndShrinkingToEmptyIsSafe() {
        var items by mutableStateOf(listOf(
            discovery("one", "First species", "audio", 20), discovery("two", "Second species", "video", 10)))
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Color(0xFF121411)).statusBarsPadding()) {
                FoundSpeciesCard(items, onSpeciesClick = {})
            }
        }
        compose.onNodeWithTag("latest-discoveries-pager").performTouchInput { swipeLeft() }
        compose.onNodeWithText("Second species").assertIsDisplayed()
        compose.runOnIdle { items = items + discovery("new", "Newest species", "image", 30) }
        compose.onNodeWithText("Newest species").assertIsDisplayed()
        compose.onNodeWithContentDescription("Descoberta 1 de 3").assertDoesNotExist()
        compose.runOnIdle { items = emptyList() }
        compose.onNodeWithText("Nenhuma descoberta ainda").assertIsDisplayed()
    }

    @Test fun longNameAndLargeFontsStayInsideThePhoto() {
        val item = discovery("long", "Pteroglossus castanotis", "audio", 1)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.5f)) {
                Column(Modifier.fillMaxSize().background(Color(0xFF121411)).statusBarsPadding()) {
                    FoundSpeciesCard(listOf(item), onSpeciesClick = {})
                    Text("Próxima seção", color = Color.White)
                }
            }
        }
        val name = compose.onNodeWithText(item.scientificName, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val photo = compose.onNodeWithTag("discovery-photo-long").fetchSemanticsNode().boundsInRoot
        assertTrue(photo.contains(name.topLeft) && photo.contains(name.bottomRight))
        compose.onNodeWithText("Próxima seção").assertIsDisplayed()
        compose.onNodeWithContentDescription("Descoberta 1 de 1").assertDoesNotExist()
        screenshot("home-album-large-font.png")
    }

    private fun screenshot(name: String) {
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        File(instrumentation.targetContext.externalCacheDir, name).outputStream().use {
            requireNotNull(instrumentation.uiAutomation.takeScreenshot()).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
