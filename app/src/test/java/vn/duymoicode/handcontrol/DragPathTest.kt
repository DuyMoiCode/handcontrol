package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.interaction.DragPath

/** Đường kéo mẫu + ép toạ độ vào màn hình (dùng cho thử `continueStroke`). */
class DragPathTest {

    @Test
    fun squareIsClosedLoopWithCorrectRadius() {
        val points = DragPath.square(500f, 800f, 100f)
        assertEquals("4 đoạn → 5 điểm", 5, points.size)
        assertEquals("điểm đầu trùng điểm cuối", points.first(), points.last())
        // mọi điểm cách tâm đúng radius theo mỗi trục
        points.forEach { (x, y) ->
            assertTrue("x ngoài phạm vi: $x", kotlin.math.abs(x - 500f) <= 100f + 0.01f)
            assertTrue("y ngoài phạm vi: $y", kotlin.math.abs(y - 800f) <= 100f + 0.01f)
        }
        assertEquals(400f to 700f, points[0])
        assertEquals(600f to 700f, points[1])
    }

    @Test
    fun clampKeepsPointsOnScreen() {
        assertEquals(0f to 0f, DragPath.clamp(-50f, -10f, 1080f, 1920f))
        assertEquals(1080f to 1920f, DragPath.clamp(2000f, 3000f, 1080f, 1920f))
        assertEquals(500f to 600f, DragPath.clamp(500f, 600f, 1080f, 1920f))
        // có lề: không sát mép
        assertEquals(12f to 12f, DragPath.clamp(0f, 0f, 1080f, 1920f, margin = 12f))
    }

    @Test
    fun interpolateProducesEvenSteps() {
        val points = DragPath.interpolate(0f, 0f, 100f, 200f, steps = 4)
        assertEquals(5, points.size)
        assertEquals(0f to 0f, points.first())
        assertEquals(100f to 200f, points.last())
        assertEquals(50f to 100f, points[2])
        // đều nhau
        assertEquals(25f, points[1].first, 0.001f)
        assertEquals(50f, points[1].second, 0.001f)
    }
}
