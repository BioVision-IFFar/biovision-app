package br.edu.iffar.biovision.data.local.notifications

import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.ui.recognition.RecognizedSpeciesItem
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.UUID

class NotificationHistoryTest {
    @Test fun legacyDiscoveriesJoinOnlyTheirExactRecognitionAndDeleteTogether() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "history-test-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val history = NotificationHistory(context, folder)
            val parent = LocalNotification(kind = "video", title = "Pronto", message = "", createdAt = 1234L,
                species = listOf(RecognizedSpeciesItem("Ramphastos toco", "Tucano", null, 0.9f)))
            val child = LocalNotification(kind = "discovery", title = "Nova especie", message = "Tucano", scientificName = "Ramphastos toco")
            val unrelated = LocalNotification(kind = "discovery", title = "Outra", message = "Outra", scientificName = "Outra especie")
            history.add(parent); history.add(child); history.add(unrelated)
            history.groupLegacyDiscoveries(listOf(br.edu.iffar.biovision.data.local.discovery.UserSpeciesDiscovery(
                "Ramphastos toco", "Tucano", 1234L, null,
                listOf(br.edu.iffar.biovision.data.local.discovery.DiscoverySource("video", "yolo11x", 1234L, null)))))
            assertEquals(parent.id, NotificationHistory(context, folder).get(child.id)?.parentId)
            assertNull(history.get(unrelated.id)?.parentId)
            history.remove(parent.id)
            assertNull(history.get(child.id))
            assertNotNull(history.get(unrelated.id))
            history.add(child.copy(parentId = parent.id))
            assertNull(history.get(child.id))
        } finally { folder.deleteRecursively() }
    }

    @Test fun resultsSurviveReloadAndDeletionDoesNotResurrectThem() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "history-test-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val history = NotificationHistory(context, folder)
            val entry = LocalNotification(kind = "video", title = "Video", message = "Aguardando", status = "queued")
            history.add(entry)
            history.update(entry.id) { it.copy(status = "ready", mediaPath = "/test/video.mp4", locationName = "Santa Maria",
                species = listOf(RecognizedSpeciesItem("Ramphastos toco", "Tucano", null, 0.95f))) }
            val restored = NotificationHistory(context, folder)
            assertEquals("Ramphastos toco", restored.get(entry.id)?.species?.single()?.scientificName)
            assertEquals("Santa Maria", restored.get(entry.id)?.locationName)
            restored.remove(entry.id)
            assertNull(restored.update(entry.id) { it.copy(message = "late completion") })
            assertTrue(NotificationHistory(context, folder).entries.value.isEmpty())
        } finally { folder.deleteRecursively() }
    }

    @Test fun progressAndSavedMediaArePersisted() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "history-test-${UUID.randomUUID()}").apply { mkdirs() }
        try {
            val history = NotificationHistory(context, folder)
            val item = LocalNotification(kind = "download", title = "Modelo", message = "Baixando", status = "running", modelId = "image")
            history.add(item)
            history.update(item.id) { it.copy(progress = 70) }
            assertEquals(70, NotificationHistory(context, folder).get(item.id)?.progress)
            history.update(item.id) { it.copy(status = "ready", saved = true) }
            assertFalse(NotificationHistory(context, folder).get(item.id)!!.active)
            assertTrue(NotificationHistory(context, folder).get(item.id)!!.saved)
        } finally { folder.deleteRecursively() }
    }

    @Test fun notificationCarriesADeepLinkAndProgress() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val entry = LocalNotification(kind = "download", title = "Modelo", message = "Baixando", status = "running", progress = 50)
        val notification = DeviceNotifications.build(context, entry, ongoing = true)
        assertNotNull(notification.contentIntent)
        assertEquals(50, notification.extras.getInt(android.app.Notification.EXTRA_PROGRESS))
        assertTrue(notification.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
    }
}
