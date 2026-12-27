package br.edu.iffar.biovision.data.local.notifications

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.ui.notifications.NotificationsScreen
import org.junit.Rule
import org.junit.Test
import android.graphics.Bitmap
import java.io.File

class NotificationSectionsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tabsDoNotMixAirCountsWithModelResults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        val air = LocalNotification(kind = "air", title = "Contagem AIR de teste", message = "Bovinos: 1")
        val normal = LocalNotification(kind = "video", title = "Reconhecimento de teste", message = "Espécie de teste")
        history.add(air)
        history.add(normal)
        try {
            compose.setContent { NotificationsScreen({}, {}) }
            compose.onNodeWithText(normal.title).assertIsDisplayed()
            compose.onNodeWithText(air.title).assertDoesNotExist()
            compose.onNodeWithText("BioVision AIR").performClick()
            compose.onNodeWithText(air.title).assertIsDisplayed()
            compose.onNodeWithText(normal.title).assertDoesNotExist()
            compose.waitForIdle()
            val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(context.getExternalFilesDir(null), "air-tests/notificacoes.png").outputStream().use {
                screenshot.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            screenshot.recycle()
            compose.onNodeWithText("Modelos").performClick()
            compose.onNodeWithText(normal.title).assertIsDisplayed()
        } finally {
            history.remove(air.id)
            history.remove(normal.id)
        }
    }
}
