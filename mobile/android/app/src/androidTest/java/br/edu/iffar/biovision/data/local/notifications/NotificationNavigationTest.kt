package br.edu.iffar.biovision.data.local.notifications

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import android.graphics.Bitmap
import android.content.Intent
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.air.AirCount
import br.edu.iffar.biovision.MainActivity
import br.edu.iffar.biovision.BioVisionApplication
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.After

class NotificationNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private var originalName: String? = null
    private var originalTerms = false
    private var originalRevision: String? = null
    private var originalAcceptedAt: Long? = null
    private lateinit var launchIntent: Intent

    @Before fun prepareOnboardingFixture() {
        launchIntent = Intent(compose.activity.intent)
        val prefs = compose.activity.getSharedPreferences("biovision_local_user", 0)
        originalName = prefs.getString("name", null)
        originalTerms = prefs.getBoolean("terms_accepted", false)
        originalRevision = prefs.getString("terms_revision", null)
        originalAcceptedAt = if (prefs.contains("terms_accepted_at")) prefs.getLong("terms_accepted_at", 0) else null
        prefs.edit().putString("name", originalName ?: "Teste").putBoolean("terms_accepted", true).commit()
        LocalUserSettings(compose.activity).saveTermsAccepted(true)
        compose.activityRule.scenario.recreate()
    }

    @After fun restoreOnboardingFixture() {
        // ActivityScenario matches lifecycle events against its original launch intent.
        compose.activityRule.scenario.onActivity { it.intent = launchIntent }
        val editor = compose.activity.getSharedPreferences("biovision_local_user", 0).edit()
            .putString("name", originalName).putBoolean("terms_accepted", originalTerms)
            .putString("terms_revision", originalRevision)
        originalAcceptedAt?.let { editor.putLong("terms_accepted_at", it) } ?: editor.remove("terms_accepted_at")
        editor.commit()
    }

    @Test fun notificationTapOpensPersistedVideoResult() {
        val context = compose.activity
        val app = context.application as BioVisionApplication
        val item = LocalNotification(kind = "video", title = "Teste de navegacao",
            status = "error", message = "Resultado de teste indisponivel", mediaPath = context.cacheDir.resolve("missing-test.mp4").path)
        app.notificationHistory.add(item)
        try {
            DeviceNotifications.build(context, item).contentIntent.send()
            compose.waitUntil(20_000) {
                compose.onAllNodesWithText(item.message).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText(item.message).assertExists()
        } finally { runBlocking { BackgroundTasks.delete(context, item.id) } }
    }

    @Test fun notificationTapOpensPersistedAirResult() {
        val context = compose.activity
        val app = context.application as BioVisionApplication
        val item = LocalNotification(kind = "air", title = "Contagem AIR pronta", message = "Bovinos: 2")
        val directory = app.notificationHistory.jobDirectory(item.id).apply { mkdirs() }
        val photo = directory.resolve("result.jpg")
        val image = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        photo.outputStream().use { image.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        image.recycle()
        app.notificationHistory.add(item.copy(airResult = StoredAirResult(AirCount("Bovinos", 2, 95, false),
            photo.absolutePath, null, null)))
        try {
            DeviceNotifications.build(context, item).contentIntent.send()
            compose.waitUntil(20_000) {
                compose.onAllNodesWithText("Contagem de espécimes").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("2x").assertIsDisplayed()
            compose.onNodeWithText("Salvar foto").assertIsDisplayed()
        } finally { runBlocking { BackgroundTasks.delete(context, item.id) } }
    }
}
