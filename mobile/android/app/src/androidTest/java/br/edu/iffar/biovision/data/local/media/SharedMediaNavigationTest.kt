package br.edu.iffar.biovision.data.local.media

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.MainActivity
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.data.local.LocalUserSettings
import br.edu.iffar.biovision.data.local.notifications.BackgroundTasks
import kotlinx.coroutines.runBlocking
import org.junit.*
import java.io.File

class SharedMediaNavigationTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private var scenario: ActivityScenario<MainActivity>? = null
    private var launchIntent: Intent? = null
    private val uris = mutableListOf<Uri>()
    private val files = mutableListOf<File>()
    private val prefs get() = context.getSharedPreferences("biovision_local_user", 0)
    private var originalPrefs: Map<String, *> = emptyMap<String, Any>()
    private var originalNotifications = emptySet<String>()

    @Before fun prepare() {
        originalPrefs = prefs.all.toMap()
        prefs.edit().putString("name", "Teste de compartilhamento").commit()
        LocalUserSettings(context).saveTermsAccepted(true)
        LocalUserSettings(context).markAirTutorialSeen()
        originalNotifications = (context.applicationContext as BioVisionApplication).notificationHistory.entries.value.map { it.id }.toSet()
    }

    @After fun cleanup() {
        launchIntent?.let { intent -> scenario?.onActivity { it.intent = intent } }
        scenario?.close()
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        runBlocking { history.entries.value.filterNot { it.id in originalNotifications }.forEach { BackgroundTasks.delete(context, it.id) } }
        uris.forEach { context.contentResolver.delete(it, null, null) }
        files.forEach { it.delete() }
        val editor = prefs.edit().clear()
        originalPrefs.forEach { (key, value) ->
            when (value) {
                is String -> editor.putString(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Long -> editor.putLong(key, value)
                is Int -> editor.putInt(key, value)
                is Float -> editor.putFloat(key, value)
            }
        }
        editor.commit()
    }

    @Test fun coldSharedPhotoOffersBothModelsAndCountsWithAir() {
        val source = File(context.getExternalFilesDir(null), "air-tests/cow.jpg")
        Assert.assertTrue("Prepare AIR test photos first", source.isFile)
        open(source, "image/jpeg")
        waitFor("Escolha o modelo")
        compose.onNodeWithText("Reconhecer foto").assertIsDisplayed()
        capture("shared-model-choice.png")
        compose.onNodeWithText("Contagem de Espécimes").performClick()
        waitFor("O que você quer contar?")
        compose.onNodeWithTag("air-category-Cattle").performClick()
        compose.onNodeWithTag("air-continue").performClick()
        waitFor("Contagem de espécimes", 90_000)
        compose.onNodeWithText("Bovinos").assertIsDisplayed()
        compose.onNodeWithText("1x").assertIsDisplayed()
        compose.onNodeWithText("Salvar foto").assertIsDisplayed()
        scenario!!.recreate()
        waitFor("Contagem de espécimes")
        compose.onNodeWithText("Escolha o modelo").assertDoesNotExist()
        compose.onNodeWithContentDescription("Mais opções").performClick()
        compose.onNodeWithText("Baixar com marcações").assertIsDisplayed()
        capture("shared-air-photo.png")
    }

    @Test fun sharedVideoOffersBothModelsAndRunsAirVideoAnalysis() {
        val source = RecognitionMediaImporterTest().createVideo(1).also(files::add)
        open(source, "video/mp4")
        waitFor("Escolha o modelo")
        compose.onNodeWithText("Reconhecer vídeo").assertIsDisplayed()
        compose.onNodeWithText("Contagem de Espécimes").performClick()
        waitFor("O que você quer contar?")
        compose.onNodeWithTag("air-category-Humans").performClick()
        compose.onNodeWithTag("air-continue").performClick()
        waitFor("Contagem de espécimes", 90_000)
        compose.onNodeWithText("0x").assertIsDisplayed()
        compose.onNodeWithText("Salvar vídeo").assertIsDisplayed()
    }

    @Test fun sharedAudioGoesDirectlyToBirdNetWithoutMicrophonePermission() {
        Assert.assertEquals("Revoke RECORD_AUDIO on the test emulator before this suite",
            PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val source = SharedMediaTest.makeWav(context).also(files::add)
        open(source, "audio/wav")
        waitFor("Áudio compartilhado")
        compose.onNodeWithText("Escolha o modelo").assertDoesNotExist()
        waitFor("Pronto para ouvir ou salvar localmente", 90_000)
        compose.onNodeWithText("Salvar").assertIsEnabled()
        compose.onNodeWithContentDescription("Ouvir audio").assertExists()
        compose.onNodeWithText("Permissao do microfone nao concedida.").assertDoesNotExist()
        Assert.assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
    }

    @Test fun recognitionChoiceUsesTheExistingSpeciesVideoWorkerNotAir() {
        val source = RecognitionMediaImporterTest().createVideo(1).also(files::add)
        open(source, "video/mp4")
        waitFor("Reconhecer vídeo")
        compose.onNodeWithText("Reconhecer vídeo").performClick()
        val history = (context.applicationContext as BioVisionApplication).notificationHistory
        compose.waitUntil(30_000) { history.entries.value.any { it.id !in originalNotifications && it.kind == "video" } }
        val item = history.entries.value.single { it.id !in originalNotifications && it.kind == "video" }
        Assert.assertTrue(item.airCategory == null)
        Assert.assertArrayEquals(source.readBytes(), File(item.mediaPath!!).readBytes())
        compose.onNodeWithText("Escolha o modelo").assertDoesNotExist()
    }

    @Test fun firstSharedCountShowsTutorialBeforeSelectingItsCategory() {
        context.getSharedPreferences("biovision_local_user", 0).edit().remove("air_tutorial_seen").commit()
        val source = File(context.getExternalFilesDir(null), "air-tests/cow.jpg")
        open(source, "image/jpeg")
        waitFor("Escolha o modelo")
        compose.onNodeWithText("Contagem de Espécimes").performClick()
        waitFor("Conheça o BioVision AIR")
        compose.onNodeWithText("O que você quer contar?").assertDoesNotExist()
        compose.onNodeWithText("Próximo").performClick()
        compose.onNodeWithText("Próximo").performClick()
        compose.onNodeWithText("Começar").performClick()
        waitFor("O que você quer contar?")
        Assert.assertTrue(LocalUserSettings(context).hasSeenAirTutorial())
        compose.onNodeWithText("Bovinos").assertIsDisplayed()
    }

    @Test fun pendingShareWaitsForTermsInsteadOfBypassingOnboarding() {
        LocalUserSettings(context).saveTermsAccepted(false)
        val source = File.createTempFile("onboarding_photo_", ".jpg", context.cacheDir).also(files::add)
        context.resources.openRawResource(br.edu.iffar.biovision.R.drawable.welcome_toucan).use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        open(source, "image/jpeg")
        waitFor("Termos e privacidade")
        compose.onNodeWithText("Escolha o modelo").assertDoesNotExist()
        waitFor("Li e concordo com os termos.")
        compose.onNodeWithText("Li e concordo com os termos.").performClick()
        compose.onNodeWithText("Continuar").performClick()
        waitFor("Pular")
        compose.onNodeWithText("Pular").performClick()
        waitFor("Escolha o modelo")
        compose.onNodeWithText("Reconhecer foto").assertIsDisplayed()
    }

    @Test fun anotherShareWhileAppIsOpenReplacesChooserAndSurvivesRecreation() {
        val source = File.createTempFile("shared_photo_", ".jpg", context.cacheDir).also(files::add)
        context.resources.openRawResource(br.edu.iffar.biovision.R.drawable.welcome_toucan).use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        open(source, "image/jpeg")
        waitFor("Reconhecer foto")
        scenario!!.recreate()
        waitFor("Reconhecer foto")
        val video = RecognitionMediaImporterTest().createVideo(1).also(files::add)
        val uri = SharedMediaTest.insert(context, video, "video/mp4").also(uris::add)
        val intent = share(uri, "video/mp4").addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        context.startActivity(intent)
        waitFor("Reconhecer vídeo")
        compose.onNodeWithText("Contagem de Espécimes").assertIsDisplayed()
    }

    private fun open(source: File, mime: String) {
        val uri = SharedMediaTest.insert(context, source, mime).also(uris::add)
        val intent = share(uri, mime)
        launchIntent = Intent(intent)
        scenario = ActivityScenario.launch(intent)
    }

    private fun share(uri: Uri, mime: String) = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)

    private fun capture(name: String) {
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { image ->
            val output = File(context.getExternalFilesDir(null), "share-tests/$name")
            output.parentFile?.mkdirs()
            output.outputStream().use { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            image.recycle()
        }
    }

    private fun waitFor(text: String, timeout: Long = 20_000) {
        compose.waitUntil(timeout) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
    }
}
