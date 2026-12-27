package br.edu.iffar.biovision.data.local.storage

import br.edu.iffar.biovision.data.local.security.AesGcmEnvelope
import br.edu.iffar.biovision.data.local.security.SoftwareAesGcmCrypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun persistsSettingsEncryptedAtRestWithoutPlaintextOnDisk() {
        val file = File(temp.newFolder("catalogo"), StorageLayout.USER_SETTINGS_FILE)
        val crypto = SoftwareAesGcmCrypto.withRandomKey()
        val store = SettingsStore(file, crypto)

        store.save(
            LocalSettingsData(
                name = "  Ana   Clara  ",
                storageKey = "abc1234567890def12345678",
                language = "PT",
                termsAccepted = true,
                termsRevision = "2026-10-03-rev1",
                termsAcceptedAtMillis = 1700000000000L,
                airTutorialSeen = true,
                notificationPermissionAsked = true
            )
        )

        assertTrue(file.isFile)
        val rawDiskBytes = file.readBytes()
        assertTrue(AesGcmEnvelope.isEnvelope(rawDiskBytes))
        val rawString = rawDiskBytes.toString(Charsets.UTF_8)
        assertFalse(rawString.contains("Ana Clara"))
        assertFalse(rawString.contains("2026-10-03-rev1"))
        assertFalse(rawString.contains("abc1234567890def"))

        val reloaded = SettingsStore(file, crypto).load()
        assertEquals("Ana Clara", reloaded.name)
        assertEquals("abc1234567890def12345678", reloaded.storageKey)
        assertEquals("pt", reloaded.language)
        assertTrue(reloaded.termsAccepted)
        assertEquals("2026-10-03-rev1", reloaded.termsRevision)
        assertEquals(1700000000000L, reloaded.termsAcceptedAtMillis)
        assertTrue(reloaded.airTutorialSeen)
        assertTrue(reloaded.notificationPermissionAsked)
    }

    @Test
    fun updateAndClearBehaveSafely() {
        val file = File(temp.newFolder("catalogo"), StorageLayout.USER_SETTINGS_FILE)
        val store = SettingsStore(file, SoftwareAesGcmCrypto.withRandomKey())

        assertNull(store.load().name)
        store.update { it.copy(name = "Carlos", airTutorialSeen = true) }
        assertEquals("Carlos", store.load().name)
        assertTrue(store.load().airTutorialSeen)

        store.clear()
        assertFalse(file.exists())
        assertNull(store.load().name)
        assertFalse(store.load().airTutorialSeen)
    }
}
