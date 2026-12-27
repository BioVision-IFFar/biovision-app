package br.edu.iffar.biovision.ui.models

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.runtime.remember
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import kotlin.math.hypot
import kotlin.math.max

internal fun revealRadius(origin: Offset, size: Size): Float = hypot(
    max(origin.x, size.width - origin.x),
    max(origin.y, size.height - origin.y)
)

@Composable
internal fun ModeCircularReveal(
    origin: Offset,
    color: Color,
    progress: () -> Float,
    clearingProgress: () -> Float
) {
    val mask = remember { Path() }
    BackHandler {}
    Canvas(
        Modifier.fillMaxSize().testTag("models-mode-reveal").pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        }
    ) {
        val radius = revealRadius(origin, size) + 1f
        mask.reset()
        mask.fillType = PathFillType.EvenOdd
        mask.addOval(Rect(origin, radius * progress()))
        val clearedRadius = radius * clearingProgress()
        if (clearedRadius > 0f) mask.addOval(Rect(origin, clearedRadius))
        drawPath(mask, color)
    }
}
