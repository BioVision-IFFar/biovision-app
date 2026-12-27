package br.edu.iffar.biovision.data.local.video

import org.junit.Assert.*
import org.junit.Test

class YoloDetectionsTest {
    private fun candidate(score: Float = 0.9f) = FloatArray(84).apply {
        this[0] = 100f; this[1] = 100f; this[2] = 60f; this[3] = 40f
        this[18] = score
    }

    @Test fun decodesBothRawLayouts() {
        val row = candidate()
        val normal = YoloDetections.decode(arrayOf(row))
        val transposed = YoloDetections.decode(Array(84) { floatArrayOf(row[it]) })
        assertEquals(normal, transposed)
        assertEquals(14, normal.single().classId)
        assertEquals(70f, normal.single().left, 0.001f)
    }

    @Test fun suppressesDuplicateBoxes() {
        assertEquals(1, YoloDetections.decode(arrayOf(candidate(), candidate(0.8f))).size)
    }

    @Test fun doesNotTurnNonAnimalsIntoAnimals() {
        val chair = candidate().apply { this[60] = 0.99f }
        val person = candidate().apply { this[4] = 0.99f }
        assertTrue(YoloDetections.decode(arrayOf(chair, person)).isEmpty())
    }

    @Test fun supportsEmbeddedNms() {
        val result = YoloDetections.decode(arrayOf(floatArrayOf(10f, 20f, 80f, 90f, 0.9f, 14f)))
        assertEquals(10f, result.single().left, 0.001f)
    }

    @Test fun keepsSeparateAnimals() {
        val second = candidate().apply { this[0] = 400f }
        assertEquals(2, YoloDetections.decode(arrayOf(candidate(), second)).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnsupportedModelOutput() {
        YoloDetections.decode(arrayOf(FloatArray(85)))
    }

    @Test fun rejectsLowConfidence() {
        assertTrue(YoloDetections.decode(arrayOf(candidate(0.1f))).isEmpty())
    }

    @Test fun acceptsAnimalWithConfidenceAboveLowerThreshold() {
        val animal = candidate(0.24f)
        val detections = YoloDetections.decode(arrayOf(animal))
        assertEquals(1, detections.size)
        assertEquals(14, detections.single().classId)
    }
}
