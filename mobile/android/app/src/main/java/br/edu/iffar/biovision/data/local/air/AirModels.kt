package br.edu.iffar.biovision.data.local.air

import java.io.File
import kotlin.math.max
import kotlin.math.min

enum class AirCategory(val classId: Int, val label: String, val singular: String) {
    Humans(0, "Humanos", "Humano"), Cattle(19, "Bovinos", "Bovino"), Horses(17, "Equinos", "Equino")
}

data class AirBox(val left: Float, val top: Float, val right: Float, val bottom: Float,
                  val score: Float, val id: Int = 0) {
    fun iou(other: AirBox): Float {
        val area = max(0f, min(right, other.right) - max(left, other.left)) *
            max(0f, min(bottom, other.bottom) - max(top, other.top))
        val union = (right - left) * (bottom - top) +
            (other.right - other.left) * (other.bottom - other.top) - area
        return if (union > 0f) area / union else 0f
    }
}

data class AirFrame(val timeUs: Long, val boxes: List<AirBox>)
data class AirCount(val category: String, val count: Int, val confidence: Int, val isVideo: Boolean)
data class AirAnalysis(val summary: AirCount, val annotatedPhoto: File, val crop: File?,
                       val annotatedVideo: File? = null)

/** Short-video IoU/centre tracker. IDs are estimates, not biometric re-identification. */
internal class AirTracker(private val maxGapUs: Long = 1_500_000L) {
    private data class Track(var box: AirBox, var timeUs: Long, var hits: Int = 1,
                             var dx: Float = 0f, var dy: Float = 0f)
    private val tracks = mutableListOf<Track>()
    private val confirmed = mutableSetOf<Int>()
    private var nextId = 1
    val count: Int get() = confirmed.size

    fun update(timeUs: Long, detections: List<AirBox>): List<AirBox> {
        tracks.removeAll { timeUs - it.timeUs > maxGapUs }
        val remaining = detections.indices.toMutableSet()
        val matched = mutableSetOf<Int>()
        val output = mutableListOf<AirBox>()
        // Global best-first assignment keeps one box from claiming multiple detections.
        val pairs = tracks.flatMap { track -> detections.mapIndexedNotNull { index, box ->
            val dt = (timeUs - track.timeUs).coerceAtLeast(1) / 1_000_000f
            val predicted = track.box.copy(left = track.box.left + track.dx * dt,
                right = track.box.right + track.dx * dt, top = track.box.top + track.dy * dt,
                bottom = track.box.bottom + track.dy * dt)
            val overlap = predicted.iou(box)
            val sizeRatio = ((box.right - box.left) * (box.bottom - box.top)) /
                ((predicted.right - predicted.left) * (predicted.bottom - predicted.top))
            val distance = kotlin.math.hypot((predicted.left + predicted.right - box.left - box.right) / 2,
                (predicted.top + predicted.bottom - box.top - box.bottom) / 2)
            val gate = max(predicted.right - predicted.left, predicted.bottom - predicted.top) * 0.65f
            if (overlap >= 0.15f || (distance < gate && sizeRatio in 0.5f..2f))
                Triple(track, index, overlap + max(0f, 0.15f - distance)) else null
        } }.sortedByDescending { it.third }
        for ((track, index) in pairs) {
            if (track.box.id in matched || index !in remaining) continue
            matched.add(track.box.id)
            remaining.remove(index)
            val box = detections[index].copy(id = track.box.id)
            val dt = (timeUs - track.timeUs).coerceAtLeast(1) / 1_000_000f
            track.dx = (box.left + box.right - track.box.left - track.box.right) / (2 * dt)
            track.dy = (box.top + box.bottom - track.box.top - track.box.bottom) / (2 * dt)
            track.box = box
            track.timeUs = timeUs
            track.hits++
            if (track.hits >= 2) confirmed.add(box.id)
            output.add(box)
        }
        for (index in remaining) {
            val box = detections[index].copy(id = nextId++)
            tracks.add(Track(box, timeUs))
            output.add(box)
        }
        return output
    }
}

internal fun boxesAt(frames: List<AirFrame>, timeUs: Long): List<AirBox> {
    val before = frames.lastOrNull { it.timeUs <= timeUs } ?: return emptyList()
    if (timeUs - before.timeUs > 300_000) return emptyList()
    val after = frames.firstOrNull { it.timeUs > timeUs } ?: return before.boxes
    val fraction = (timeUs - before.timeUs).toFloat() / (after.timeUs - before.timeUs)
    return before.boxes.map { box ->
        val next = after.boxes.firstOrNull { it.id == box.id } ?: return@map box
        fun blend(a: Float, b: Float) = a + (b - a) * fraction
        box.copy(left = blend(box.left, next.left), top = blend(box.top, next.top),
            right = blend(box.right, next.right), bottom = blend(box.bottom, next.bottom))
    }
}
