package br.edu.iffar.biovision.data.local.video

import kotlin.math.max
import kotlin.math.min

internal data class YoloDetection(
    val left: Float, val top: Float, val right: Float, val bottom: Float,
    val score: Float, val classId: Int
)
internal object YoloDetections {
    const val MIN_ANIMAL_SCORE = 0.22f

    // Raw COCO exports and exports with embedded NMS have different layouts.
    fun decode(matrix: Array<FloatArray>, minScore: Float = MIN_ANIMAL_SCORE,
               allowedClasses: Set<Int> = (14..23).toSet(), maxDetections: Int = 12): List<YoloDetection> {
        require(maxDetections > 0)
        require(matrix.isNotEmpty() && matrix.all { it.size == matrix[0].size }) {
            "Saida YOLO vazia ou irregular."
        }
        val transposed = matrix.size == 84
        val embeddedNms = matrix[0].size == 6 && !transposed
        require(transposed || matrix[0].size == 84 || embeddedNms) {
            "Formato YOLO incompativel: ${matrix.size} x ${matrix[0].size}. Esperado detector COCO com 80 classes."
        }
        val count = if (transposed) matrix[0].size else matrix.size
        val candidates = (0 until count).mapNotNull { i ->
            fun value(j: Int) = if (transposed) matrix[j][i] else matrix[i][j]
            val classId = if (embeddedNms) value(5).toInt() else (0 until 80).maxBy { value(it + 4) }
            val score = value(if (embeddedNms) 4 else classId + 4)
            if (classId !in allowedClasses || !score.isFinite() || score < minScore) return@mapNotNull null
            val box = if (embeddedNms) {
                YoloDetection(value(0), value(1), value(2), value(3), score, classId)
            } else {
                YoloDetection(value(0) - value(2) / 2, value(1) - value(3) / 2,
                    value(0) + value(2) / 2, value(1) + value(3) / 2, score, classId)
            }
            box.takeIf { it.left.isFinite() && it.top.isFinite() && it.right.isFinite() &&
                it.bottom.isFinite() && it.right > it.left && it.bottom > it.top }
        }.sortedByDescending { it.score }
        val kept = mutableListOf<YoloDetection>()
        for (candidate in candidates) {
            if (kept.none { it.classId == candidate.classId && iou(it, candidate) > 0.45f }) {
                kept.add(candidate)
                if (kept.size == maxDetections) break
            }
        }
        return kept
    }

    private fun iou(a: YoloDetection, b: YoloDetection): Float {
        val intersection = max(0f, min(a.right, b.right) - max(a.left, b.left)) *
            max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        return intersection / ((a.right - a.left) * (a.bottom - a.top) +
            (b.right - b.left) * (b.bottom - b.top) - intersection)
    }
}
