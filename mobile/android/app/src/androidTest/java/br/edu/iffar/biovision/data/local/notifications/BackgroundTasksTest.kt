package br.edu.iffar.biovision.data.local.notifications

import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import br.edu.iffar.biovision.BioVisionApplication
import br.edu.iffar.biovision.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class BackgroundTasksTest {
    @Test fun videoFailureIsPersistedAndCanBeDeleted() = runBlocking<Unit> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val app = context.applicationContext as BioVisionApplication
        val sample = File(context.cacheDir, "invalid-test-${UUID.randomUUID()}.mp4")
        sample.writeText("not a video")
        var job: String? = null
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            job = BackgroundTasks.enqueueVideo(context, sample, "Local de teste")
            val result = withTimeout(90_000) {
                app.notificationHistory.entries.first { entries -> entries.any { it.id == job && it.status == "error" } }
                    .single { it.id == job }
            }
            assertFalse(result.active)
            assertTrue(result.message.isNotBlank())
            assertEquals("Local de teste", result.locationName)
            assertTrue(File(result.mediaPath!!).exists())
            assertEquals("error", NotificationHistory(context).get(job)?.status)
            BackgroundTasks.delete(context, job)
            assertNull(app.notificationHistory.get(job))
            assertFalse(app.notificationHistory.jobDirectory(job).exists())
        } finally {
            job?.let { BackgroundTasks.delete(context, it) }
            sample.delete()
            scenario.close()
        }
    }
}
