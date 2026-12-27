package br.edu.iffar.biovision.data.local

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.ui.settings.LicensesScreen
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class LegalDocumentsSmokeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun noticesAreReadableAndCanBeOpenedOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val notices = ThirdPartyLicenses.load(context)
        assertTrue(notices.isNotEmpty())
        notices.forEach { assertTrue(ThirdPartyLicenses.read(context, it).isNotBlank()) }
        compose.setContent { LicensesScreen(onNavigateBack = {}) }
        val notice = notices.first { it.file == "BirdNET-Analyzer-LICENSE.txt" }
        compose.waitUntil(timeoutMillis = 10000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Licenças e créditos").assertIsDisplayed()
        File(context.externalCacheDir, "licenses-screen.png").outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(notice.title))
        compose.onNodeWithText(notice.title).performClick()
        compose.waitUntil(timeoutMillis = 10000) {
            compose.onAllNodesWithText("Permission is hereby granted", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Permission is hereby granted", substring = true).assertIsDisplayed()
    }

    @Test fun teamScopeAndFullGplCanBeReadOffline() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val notices = ThirdPartyLicenses.load(context)
        val scope = notices.single { it.file == "BioVision-AVISO.txt" }
        val license = notices.single { it.file == "BioVision-GPL-3.0.txt" }
        assertTrue(ThirdPartyLicenses.read(context, scope).contains("GPL-3.0-only"))
        assertTrue(ThirdPartyLicenses.read(context, scope).contains("CC BY-NC-SA 4.0"))
        assertTrue(ThirdPartyLicenses.read(context, license).contains("13. Use with the GNU Affero General Public License."))
        compose.setContent { LicensesScreen(onNavigateBack = {}) }
        compose.waitUntil(timeoutMillis = 10000) {
            compose.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(license.title))
        compose.onNodeWithText(license.title).performClick()
        compose.onNodeWithText("GNU GENERAL PUBLIC LICENSE", substring = true).assertIsDisplayed()
    }
}
