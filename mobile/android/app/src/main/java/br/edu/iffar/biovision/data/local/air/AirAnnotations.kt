package br.edu.iffar.biovision.data.local.air

import android.graphics.*
import kotlin.math.roundToInt

internal object AirAnnotations {
    fun draw(canvas: Canvas, category: AirCategory, boxes: List<AirBox>) {
        val width = canvas.width.toFloat()
        val height = canvas.height.toFloat()
        val textSize = (minOf(width, height) * 0.035f).coerceIn(14f, 40f)
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(41, 182, 246); style = Paint.Style.STROKE; strokeWidth = maxOf(2f, width / 400)
        }
        val background = Paint().apply { color = Color.rgb(41, 182, 246) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; this.textSize = textSize }
        val labels = mutableListOf<RectF>()
        for (box in boxes) {
            val rect = RectF(box.left * width, box.top * height, box.right * width, box.bottom * height)
            canvas.drawRect(rect, line)
            val label = "${category.singular}${if (box.id > 0) " #${box.id}" else ""} | ${(box.score * 100).roundToInt()}%"
            val x = rect.left.coerceAtMost(maxOf(0f, width - text.measureText(label) - 12))
            val defaultY = maxOf(textSize + 8, rect.top)
            val candidates = (0..8).map { step ->
                val y = (defaultY + step * (textSize + 14)).coerceAtMost(height - 4)
                RectF(x, y - textSize - 8, minOf(width, x + text.measureText(label) + 12), y + 4)
            }
            val labelRect = candidates.firstOrNull { candidate -> labels.none { RectF.intersects(it, candidate) } } ?: candidates.first()
            labels.add(labelRect)
            val y = labelRect.bottom - 4
            canvas.drawRect(labelRect, background)
            canvas.drawText(label, x + 6, y - 2, text)
        }
    }
}
