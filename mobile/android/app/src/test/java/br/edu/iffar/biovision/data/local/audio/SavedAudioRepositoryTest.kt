package br.edu.iffar.biovision.data.local.audio

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import br.edu.iffar.biovision.ui.audio.toUiModel

class SavedAudioRepositoryTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun source(): File = temporary.newFile().apply { writeBytes(ByteArray(140) { it.toByte() }) }

    @Test fun persistsRecordingLocationAndDisplaysItAfterReload() {
        val root = temporary.newFolder()
        val location = "FREDERICO WESTPHALEN, RIO GRANDE DO SUL, BR"
        val saved = SavedAudioRepository(root).save(source(), emptyList(), location)
        val reloaded = SavedAudioRepository(root).find(saved.id)!!
        assertEquals(location, reloaded.locationName)
        assertEquals(location, reloaded.toUiModel().fullLocation)
    }

    @Test fun oldMetadataWithoutLocationStillLoads() {
        val root = temporary.newFolder()
        val repository = SavedAudioRepository(root)
        val saved = repository.save(source(), emptyList())
        File(saved.file.parentFile, "${saved.id}.json").writeText("""{"createdAt":123456789,"recognitions":[]}""")
        val reloaded = repository.find(saved.id)!!
        assertNull(reloaded.locationName)
        assertEquals("Localização não registrada", reloaded.toUiModel().fullLocation)
    }

    @Test fun savesFileAndRecognitionsAcrossRepositoryInstances() {
        val root = temporary.newFolder()
        val source = source()
        val bird = BirdNetRecognition("Turdus rufiventris", "Sabia", 92, "https://example.org/bird.jpg")
        val saved = SavedAudioRepository(root).save(source, listOf(bird))
        val reloaded = SavedAudioRepository(root).find(saved.id)!!
        assertArrayEquals(source.readBytes(), reloaded.file.readBytes())
        assertEquals(listOf(bird), reloaded.recognitions)
        assertEquals(saved.createdAt, reloaded.createdAt)
        assertTrue(source.exists())
    }

    @Test fun discoversOldWavWithoutInventingRecognitions() {
        val root = temporary.newFolder()
        val legacy = File(root, "audio_records/2026/09/biovision_20260901_081200.wav")
        legacy.parentFile!!.mkdirs()
        legacy.writeBytes(source().readBytes())
        val records = SavedAudioRepository(root).all()
        assertEquals(1, records.size)
        assertEquals(legacy, records.single().file)
        assertTrue(records.single().recognitions.isEmpty())
    }

    @Test fun ignoresPreviewPendingAndMissingAudioFiles() {
        val root = temporary.newFolder()
        val folder = File(root, "audio_records").apply { mkdirs() }
        File(folder, "orphan.json").writeText("{}")
        File(folder, "test.wav.pending").writeBytes(source().readBytes())
        File(folder, "empty.wav").writeBytes(ByteArray(44))
        File(root, "preview.wav").writeBytes(source().readBytes())
        assertTrue(SavedAudioRepository(root).all().isEmpty())
    }

    @Test fun corruptMetadataDoesNotHidePlayableAudio() {
        val root = temporary.newFolder()
        val repository = SavedAudioRepository(root)
        val record = repository.save(source(), emptyList())
        File(record.file.parentFile, "${record.id}.json").writeText("broken")
        assertNotNull(repository.find(record.id))
        assertTrue(repository.find(record.id)!!.recognitions.isEmpty())
    }

    @Test fun consecutiveSavesHaveUniqueFilesAndUnknownIdIsNotResolved() {
        val repository = SavedAudioRepository(temporary.newFolder())
        val first = repository.save(source(), emptyList())
        val second = repository.save(source(), emptyList())
        assertNotEquals(first.id, second.id)
        assertEquals(2, repository.all().size)
        assertNull(repository.find("../../preview"))
    }

    @Test fun emptyRecordingIsRejected() {
        val repository = SavedAudioRepository(temporary.newFolder())
        assertThrows(IllegalArgumentException::class.java) { repository.save(temporary.newFile(), emptyList()) }
        assertTrue(repository.all().isEmpty())
    }
}
