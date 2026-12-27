package br.edu.iffar.biovision.ui.models

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot

class ModelsModeTest {
    @Test fun circularRevealCoversEveryCornerIncludingTheBottomBar() {
        for (size in listOf(Size(320f, 800f), Size(1080f, 2340f))) {
            for (origin in listOf(Offset(64f, 560f), Offset(size.width / 2, size.height / 2), Offset.Zero)) {
                val radius = revealRadius(origin, size)
                for (corner in listOf(Offset.Zero, Offset(size.width, 0f), Offset(0f, size.height), Offset(size.width, size.height))) {
                    assertTrue(radius >= hypot(corner.x - origin.x, corner.y - origin.y))
                }
            }
        }
    }

    @Test fun returningToRecognitionPreservesTheOriginalGreens() {
        assertEquals(Color(0xFF4CAF50), ModelsMode.Recognition.actionColor)
        assertEquals(Color(0xFF3DD368), ModelsMode.Recognition.navigationColor)
        assertEquals(Color(0xFF8BEA52), ModelsMode.Recognition.highlightColor)
        assertEquals(Color(0xFF2196F3), ModelsMode.Air.actionColor)
        assertEquals(ModelsMode.Air.actionColor, ModelsMode.Air.navigationColor)
    }
}
