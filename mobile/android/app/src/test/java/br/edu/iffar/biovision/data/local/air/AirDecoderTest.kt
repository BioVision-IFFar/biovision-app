package br.edu.iffar.biovision.data.local.air

import br.edu.iffar.biovision.data.local.video.YoloDetections
import org.junit.Assert.*
import org.junit.Test

class AirDecoderTest {
    @Test fun humansAreDecodedOnlyWhenExplicitlyEnabled() {
        val matrix = arrayOf(floatArrayOf(1f, 1f, 10f, 10f, 0.9f, 0f))
        assertTrue(YoloDetections.decode(matrix).isEmpty())
        assertEquals(1, YoloDetections.decode(matrix, allowedClasses = setOf(0)).size)
        assertTrue(YoloDetections.decode(matrix, allowedClasses = setOf(19)).isEmpty())
    }
    @Test fun airIsNotLimitedToTwelveObjectsAndNmsRemovesDuplicates() {
        val boxes = (0 until 20).map { i -> floatArrayOf(i * 20f, 1f, i * 20f + 10f, 10f, 0.9f, 19f) }
        val matrix = (boxes + listOf(boxes.first().copyOf())).toTypedArray()
        assertEquals(12, YoloDetections.decode(matrix).size)
        assertEquals(20, YoloDetections.decode(matrix, allowedClasses = setOf(19), maxDetections = 300).size)
    }
}
