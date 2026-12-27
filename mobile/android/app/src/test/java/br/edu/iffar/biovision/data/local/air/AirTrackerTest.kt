package br.edu.iffar.biovision.data.local.air

import org.junit.Assert.*
import org.junit.Test

class AirTrackerTest {
    private fun box(x: Float) = AirBox(x, 0.2f, x + 0.1f, 0.5f, 0.9f)
    @Test fun categoriesMatchCocoAndOnlyThreeAreAvailable() {
        assertEquals(listOf(0, 19, 17), AirCategory.entries.map { it.classId })
    }
    @Test fun repeatedFramesDoNotIncreaseCount() {
        val tracker = AirTracker()
        val first = tracker.update(0, listOf(box(0.2f))).single().id
        repeat(30) { assertEquals(first, tracker.update((it + 1) * 200_000L, listOf(box(0.2f))).single().id) }
        assertEquals(1, tracker.count)
    }
    @Test fun movingIndividualKeepsItsId() {
        val tracker = AirTracker()
        val id = tracker.update(0, listOf(box(0.1f))).single().id
        repeat(10) { assertEquals(id, tracker.update((it + 1) * 200_000L, listOf(box(0.1f + (it + 1) * 0.03f))).single().id) }
        assertEquals(1, tracker.count)
    }
    @Test fun fiveSimultaneousIndividualsHaveFiveDistinctIds() {
        val tracker = AirTracker()
        val detections = (0..4).map { box(it * 0.18f) }
        tracker.update(0, detections)
        val second = tracker.update(200_000, detections.reversed())
        assertEquals(5, second.map { it.id }.toSet().size)
        assertEquals(5, tracker.count)
    }
    @Test fun briefOcclusionKeepsIdentityButLongAbsenceCreatesANewTrack() {
        val tracker = AirTracker()
        val id = tracker.update(0, listOf(box(0.3f))).single().id
        tracker.update(200_000, listOf(box(0.3f)))
        tracker.update(400_000, emptyList())
        assertEquals(id, tracker.update(800_000, listOf(box(0.3f))).single().id)
        assertEquals(1, tracker.count)
        assertNotEquals(id, tracker.update(3_000_000, listOf(box(0.3f))).single().id)
        tracker.update(3_200_000, listOf(box(0.3f)))
        assertEquals(2, tracker.count)
    }
    @Test fun isolatedSingleFrameFalsePositiveIsNotCounted() {
        val tracker = AirTracker()
        tracker.update(0, listOf(box(0.3f)))
        tracker.update(200_000, emptyList())
        assertEquals(0, tracker.count)
    }
    @Test fun sampledBoxesInterpolateAndNeverLingerPastTheirWindow() {
        val frames = listOf(AirFrame(0, listOf(box(0.1f).copy(id = 1))),
            AirFrame(200_000, listOf(box(0.3f).copy(id = 1))))
        assertEquals(0.2f, boxesAt(frames, 100_000).single().left, 0.001f)
        assertTrue(boxesAt(frames, 600_000).isEmpty())
    }
}
