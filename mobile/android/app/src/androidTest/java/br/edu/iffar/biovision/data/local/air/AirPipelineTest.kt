package br.edu.iffar.biovision.data.local.air

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.data.local.media.RecognitionMediaImporterTest
import br.edu.iffar.biovision.data.local.photo.SavedPhotoRepository
import br.edu.iffar.biovision.data.local.video.SavedVideoRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class AirPipelineTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private fun fixture() = File(context.getExternalFilesDir(null), "air-tests/bus.jpg").also { check(it.isFile) }
    @Test fun bundledModelAlsoDetectsCattleAndHorses() {
        AirDetector(context).use { detector ->
            for ((file, category) in listOf("cow.jpg" to AirCategory.Cattle, "horse.jpg" to AirCategory.Horses)) {
                val source = BitmapFactory.decodeFile(File(context.getExternalFilesDir(null), "air-tests/$file").absolutePath)
                try { assertTrue("$category must be detected", detector.detect(source, category).isNotEmpty()) }
                finally { source.recycle() }
            }
        }
    }

    @Test fun bundledModelCountsHumansAndDoesNotTurnThemIntoCattle() = runBlocking {
        val source = BitmapFactory.decodeFile(fixture().absolutePath)
        try {
            AirDetector(context).use { detector ->
                assertTrue("Official bus fixture must contain people", detector.detect(source, AirCategory.Humans).isNotEmpty())
                assertTrue(detector.detect(source, AirCategory.Cattle).isEmpty())
                assertTrue(detector.detect(source, AirCategory.Horses).isEmpty())
            }
        } finally { source.recycle() }
    }

    @Test fun photoResultUsesRealCropAndPersistsAnnotatedPixelsAndCount() = runBlocking {
        val result = AirAnalyzer(context).analyze(fixture(), false, AirCategory.Humans) { _, _ -> }
        val storage = File(context.cacheDir, "air-persistence-test").apply { mkdirs() }
        try {
            assertTrue(result.summary.count > 0)
            assertNotNull(result.crop)
            assertTrue(result.crop!!.length() > 0)
            assertFalse(fixture().readBytes().contentEquals(result.annotatedPhoto.readBytes()))
            val repository = SavedPhotoRepository(storage)
            val saved = repository.save(result.annotatedPhoto, emptyList(), "Local de teste", result.summary)
            assertArrayEquals(result.annotatedPhoto.readBytes(), saved.file.readBytes())
            assertEquals(result.summary, repository.find(saved.id)!!.airCount)
            assertTrue(repository.find(saved.id)!!.recognitions.isEmpty())
            assertTrue(repository.delete(saved.id))
        } finally { result.annotatedPhoto.parentFile?.deleteRecursively(); storage.deleteRecursively() }
    }

    @Test fun videoExportActuallyBurnsBoxesIntoMp4AndKeepsDuration() = runBlocking {
        val source = RecognitionMediaImporterTest().createVideo(2)
        val output = File(context.cacheDir, "air-overlay-test.mp4")
        output.delete()
        try {
            val box = AirBox(0.25f, 0.25f, 0.75f, 0.75f, 0.9f, 1)
            val frames = (0..9).map { AirFrame(it * 200_000L, listOf(box)) }
            AirVideoExporter.export(context, source, output, AirCategory.Cattle, frames)
            assertTrue(output.length() > 0)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(output.absolutePath)
                assertTrue(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() in 1800..2200)
                val image = retriever.getFrameAtTime(500_000, MediaMetadataRetriever.OPTION_CLOSEST)!!
                try {
                    val pixel = image.getPixel(image.width / 4, image.height / 2)
                    assertTrue("A blue box must be encoded into the file", Color.blue(pixel) > 120 && Color.blue(pixel) > Color.red(pixel))
                } finally { image.recycle() }
            } finally { retriever.release() }
            val repository = SavedVideoRepository(File(context.cacheDir, "air-video-persistence"))
            val summary = AirCount("Bovinos", 1, 90, true)
            val record = repository.save(output, emptyList(), airCount = summary)
            assertEquals(summary, repository.find(record.id)!!.airCount)
            assertTrue(repository.delete(record.id))
        } finally { source.delete(); output.delete() }
    }

    @Test fun emptyVideoCompletesWithZeroCountAndAnExportableVideo() = runBlocking {
        val source = RecognitionMediaImporterTest().createVideo(1)
        var result: AirAnalysis? = null
        try {
            result = AirAnalyzer(context).analyze(source, true, AirCategory.Cattle) { _, _ -> }
            assertEquals(0, result.summary.count)
            assertTrue(result.annotatedVideo!!.length() > 0)
        } finally { source.delete(); result?.annotatedPhoto?.parentFile?.deleteRecursively() }
    }

    @Test fun thirtySecondAirVideoIsAnalyzedAndExportedWithoutTruncation() = runBlocking {
        val source = RecognitionMediaImporterTest().createVideo(30)
        var result: AirAnalysis? = null
        try {
            result = AirAnalyzer(context).analyze(source, true, AirCategory.Cattle) { _, _ -> }
            assertEquals(0, result.summary.count)
            val retriever = android.media.MediaMetadataRetriever()
            try {
                retriever.setDataSource(result.annotatedVideo!!.absolutePath)
                val duration = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                assertTrue("Exported duration: $duration", duration in 29_000..30_000)
            } finally { retriever.release() }
        } finally { source.delete(); result?.annotatedPhoto?.parentFile?.deleteRecursively() }
    }
}
