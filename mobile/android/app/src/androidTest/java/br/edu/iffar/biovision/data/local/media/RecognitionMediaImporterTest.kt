package br.edu.iffar.biovision.data.local.media

import android.content.ContentValues
import android.content.Intent
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.platform.app.InstrumentationRegistry
import br.edu.iffar.biovision.R
import br.edu.iffar.biovision.data.local.air.AirLimits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RecognitionMediaImporterTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun pickerAcceptsImagesAndVideosWithoutCameraPermission() {
        val intent = ActivityResultContracts.OpenDocument().createIntent(context, arrayOf("image/*", "video/*"))
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.action)
        assertArrayEquals(arrayOf("image/*", "video/*"), intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
    }

    @Test fun galleryPhotoRemainsAnImageAndKeepsItsBytes() = runBlocking {
        val bytes = context.resources.openRawResource(R.drawable.welcome_toucan).use { it.readBytes() }
        val uri = insertMedia(bytes, video = false)
        try {
            val media = RecognitionMediaImporter.import(context, uri)
            try {
                assertFalse(media.isVideo)
                assertArrayEquals(bytes, media.file.readBytes())
            } finally { media.file.delete() }
        } finally { context.contentResolver.delete(uri, null, null) }
    }

    @Test fun fifteenSecondGalleryVideoUsesVideoRecognitionWithoutChangingTheFile() = runBlocking {
        val source = createVideo(seconds = 15)
        val uri = insertMedia(source.readBytes(), video = true)
        try {
            val media = RecognitionMediaImporter.import(context, uri)
            try {
                assertTrue(media.isVideo)
                assertArrayEquals(source.readBytes(), media.file.readBytes())
            } finally { media.file.delete() }
        } finally {
            context.contentResolver.delete(uri, null, null)
            source.delete()
        }
    }

    @Test fun videoOverFifteenSecondsIsRejectedAndItsTemporaryCopyRemoved() = runBlocking {
        val source = createVideo(seconds = 16)
        try { assertRejected(source, "15 segundos") } finally { source.delete() }
    }

    @Test fun thirtySecondVideoIsAcceptedOnlyWithAirLimit() = runBlocking {
        val source = createVideo(seconds = 30)
        try {
            val media = RecognitionMediaImporter.import(context, Uri.fromFile(source), AirLimits.MAX_VIDEO_DURATION_MS)
            try {
                assertTrue(media.isVideo)
                assertArrayEquals(source.readBytes(), media.file.readBytes())
            } finally { media.file.delete() }
            assertRejected(source, "15 segundos")
        } finally { source.delete() }
    }

    @Test fun airRejectsVideosOverThirtySecondsAndRemovesTemporaryCopy() = runBlocking {
        val source = createVideo(seconds = 31)
        try { assertRejected(source, "30 segundos", AirLimits.MAX_VIDEO_DURATION_MS) } finally { source.delete() }
    }

    @Test fun corruptVideoEmptyPhotoAndUnsupportedFileAreRejected() = runBlocking {
        val video = File.createTempFile("invalid_video_", ".mp4", context.cacheDir)
        val photo = File.createTempFile("empty_photo_", ".jpg", context.cacheDir)
        val text = File.createTempFile("not_media_", ".txt", context.cacheDir)
        try {
            video.writeText("This is not a video")
            assertRejected(video, "vídeo")
            assertRejected(photo, "vazio")
            assertRejected(text, "foto ou um vídeo")
        } finally {
            video.delete()
            photo.delete()
            text.delete()
        }
    }

    private suspend fun assertRejected(source: File, messagePart: String,
                                       maxDuration: Long = RecognitionMediaImporter.MAX_VIDEO_DURATION_MS) {
        val directory = File(context.cacheDir, "selected_media")
        val before = directory.list()?.toSet().orEmpty()
        try {
            RecognitionMediaImporter.import(context, Uri.fromFile(source), maxDuration)
            fail("Invalid media must not reach recognition")
        } catch (error: IllegalArgumentException) {
            assertTrue(error.message.orEmpty(), error.message.orEmpty().contains(messagePart))
        }
        assertEquals(before, directory.list()?.toSet().orEmpty())
    }

    private fun insertMedia(bytes: ByteArray, video: Boolean): Uri {
        val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val uri = requireNotNull(context.contentResolver.insert(collection, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "biovision_import_test_${System.nanoTime()}.${if (video) "mp4" else "jpg"}")
            put(MediaStore.MediaColumns.MIME_TYPE, if (video) "video/mp4" else "image/jpeg")
        }))
        requireNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(bytes) }
        return uri
    }

    // Tiny real MP4 fixtures exercise Android's duration reader without downloaded models.
    internal fun createVideo(seconds: Int): File {
        val file = File.createTempFile("import_video_fixture_", ".mp4", context.cacheDir)
        val codec = MediaCodec.createEncoderByType("video/avc")
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            val fps = 2
            codec.configure(MediaFormat.createVideoFormat("video/avc", 128, 96).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, 64_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val frame = ByteArray(128 * 96 * 3 / 2) { index -> if (index < 128 * 96) 16 else 128.toByte() }
            var queued = 0
            var eosQueued = false
            var finished = false
            var track = -1
            val info = MediaCodec.BufferInfo()
            val deadline = System.nanoTime() + 30_000_000_000L
            while (!finished) {
                check(System.nanoTime() < deadline) { "Video fixture encoder timed out" }
                if (!eosQueued) {
                    val input = codec.dequeueInputBuffer(10_000)
                    if (input >= 0) {
                        val timestamp = queued * 1_000_000L / fps
                        if (queued == seconds * fps) {
                            codec.queueInputBuffer(input, 0, 0, timestamp, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosQueued = true
                        } else {
                            requireNotNull(codec.getInputBuffer(input)).apply { clear(); put(frame) }
                            codec.queueInputBuffer(input, 0, frame.size, timestamp, 0)
                            queued++
                        }
                    }
                }
                val output = codec.dequeueOutputBuffer(info, 10_000)
                if (output == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    started = true
                } else if (output >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        check(started)
                        muxer.writeSampleData(track, requireNotNull(codec.getOutputBuffer(output)), info)
                    }
                    finished = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    codec.releaseOutputBuffer(output, false)
                }
            }
        } finally {
            codec.release()
            if (started) muxer.stop()
            muxer.release()
        }
        return file
    }
}
