package br.edu.iffar.biovision.ui.species

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class SpeciesGalleryFiltersTest {
    @get:Rule val compose = createComposeRule()

    @Test fun locationSheetListsEveryPlaceAndClearingItKeepsRecentOrder() {
        val cities = (1..8).map { "Cidade $it, Rio Grande do Sul, BR" }
        var order by mutableStateOf(DiscoveryOrder.NAME)
        var location by mutableStateOf<String?>(null)
        compose.setContent {
            Box(Modifier.fillMaxSize().background(Color(0xFF121411))) {
                SpeciesGalleryFilters(order, location, cities.map { DiscoveryPlace(it, 1) },
                    onOrder = { order = it }, onLocation = { location = it })
            }
        }
        compose.onNodeWithText("Ordem alfabética").assertIsSelected()
        cities.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
        compose.onNodeWithText("Descobertas recentes").performClick().assertIsSelected()
        compose.onNodeWithContentDescription("Filtrar por localização").performClick()
        compose.onNodeWithText("Sem filtro de localização").assertIsDisplayed()
        compose.onNodeWithText("Sem localização").assertDoesNotExist()
        screenshot("species-places-sheet.png")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(cities.last()))
        compose.onNodeWithText(cities.last()).performClick()
        compose.waitUntil { compose.onAllNodesWithText("Local da descoberta").fetchSemanticsNodes().isEmpty() }
        compose.runOnIdle {
            assertEquals(cities.last(), location)
            assertEquals(DiscoveryOrder.NEWEST, order)
        }
        compose.onNodeWithText(cities.last()).assertDoesNotExist()
        compose.onNodeWithText("Descobertas recentes").assertIsSelected()
        screenshot("species-filters-bar.png")
        compose.onNodeWithContentDescription("Filtrar por localização").performClick()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Sem filtro de localização"))
        compose.onNodeWithText("Sem filtro de localização").performClick()
        compose.runOnIdle {
            assertEquals(null, location)
            assertEquals(DiscoveryOrder.NEWEST, order)
        }
    }

    @Test fun emptyHistoryStillAllowsRemovingLocationFilter() {
        var location by mutableStateOf<String?>(null)
        compose.setContent {
            SpeciesGalleryFilters(DiscoveryOrder.NAME, location, emptyList(), onOrder = {}, onLocation = { location = it })
        }
        compose.onNodeWithContentDescription("Filtrar por localização").performClick()
        compose.onNodeWithText("Sem filtro de localização").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(null, location) }
    }

    private fun screenshot(name: String) {
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        File(context.externalCacheDir, name).outputStream().use {
            requireNotNull(instrumentation.uiAutomation.takeScreenshot()).compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
