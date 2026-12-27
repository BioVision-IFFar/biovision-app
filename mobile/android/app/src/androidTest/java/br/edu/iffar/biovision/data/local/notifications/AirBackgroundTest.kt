package br.edu.iffar.biovision.data.local.notifications

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.Lifecycle
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.MainActivity
import br.edu.iffar.biovision.data.local.air.AirCategory
import br.edu.iffar.biovision.data.local.media.RecognitionMediaImporterTest
import br.edu.iffar.biovision.ui.air.AirViewModel
import br.edu.iffar.biovision.ui.air.AirState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AirBackgroundTest {
    @Test fun photoJobRemainsReadableAfterClosingResultAndReloadingHistory() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as BioVisionApplication
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var id: String? = null
        val model = AirViewModel(app)
        try {
            id = BackgroundTasks.enqueueAir(context,
                File(context.getExternalFilesDir(null), "air-tests/cow.jpg"), false, AirCategory.Cattle, "Local AIR")
            withContext(Dispatchers.Main) { model.openBackgroundResult(id); model.dismiss() }
            val item = awaitResult(app, id)
            assertEquals("ready", item.status)
            assertTrue(item.airResult!!.summary.count > 0)
            assertTrue(item.species.isEmpty())
            assertEquals("Local AIR", item.locationName)
            val restored = NotificationHistory(context).get(id)!!.airResult!!.analysis()
            assertTrue(restored.annotatedPhoto.isFile)
            assertTrue(restored.crop!!.isFile)
            withContext(Dispatchers.Main) { model.openBackgroundResult(id) }
            withTimeout(10_000) { model.state.first { it is AirState.Result } }
            withContext(Dispatchers.Main) { model.dismiss() }
            assertTrue(restored.annotatedPhoto.isFile)
            BackgroundTasks.delete(context, id)
            assertNull(app.notificationHistory.get(id))
            assertFalse(app.notificationHistory.jobDirectory(id).exists())
        } finally {
            withContext(Dispatchers.Main) { model.dismiss() }
            id?.let { BackgroundTasks.delete(context, it) }
            scenario.close()
        }
    }

    @Test fun videoContinuesWhenActivityIsStoppedAndRetainsAnnotatedMp4() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as BioVisionApplication
        val video = RecognitionMediaImporterTest().createVideo(1)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        var id: String? = null
        try {
            id = BackgroundTasks.enqueueAir(context, video, true, AirCategory.Horses, null)
            withTimeout(30_000) { app.notificationHistory.entries.first { entries ->
                entries.any { it.id == id && it.status != "queued" }
            } }
            scenario.moveToState(Lifecycle.State.CREATED)
            val result = awaitResult(app, id)
            assertEquals("ready", result.status)
            val stored = result.airResult!!
            assertTrue(stored.summary.isVideo)
            assertEquals(0, stored.summary.count)
            assertTrue(stored.analysis().annotatedVideo!!.length() > 0)
        } finally {
            id?.let { BackgroundTasks.delete(context, it) }
            video.delete()
            scenario.close()
        }
    }

    private suspend fun awaitResult(app: BioVisionApplication, id: String): LocalNotification = withTimeout(90_000) {
        app.notificationHistory.entries.first { entries -> entries.any { it.id == id && !it.active } }
            .single { it.id == id }
    }
}
