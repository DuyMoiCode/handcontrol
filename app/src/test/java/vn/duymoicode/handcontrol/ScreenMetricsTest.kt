package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.interaction.PointerMapper
import vn.duymoicode.handcontrol.interaction.ScreenMetrics

/** Mọi con số phải suy ra từ dp × density, để 720p / 1080p / 1440p / tablet cho cảm giác như nhau. */
class ScreenMetricsTest {

    /** (rộng, cao, density) của các máy thật hay gặp. */
    private val devices = listOf(
        Triple(720, 1600, 2.0f),     // máy 720p
        Triple(1080, 2400, 2.75f),   // phổ thông
        Triple(1200, 2670, 3.0f),    // Xiaomi 15 của bạn
        Triple(1440, 3200, 3.5f),    // 2K
        Triple(1600, 2560, 2.0f),    // tablet
        Triple(2560, 1600, 2.0f)     // tablet xoay ngang
    )

    @Test
    fun marginAndWindowScaleWithDensity() {
        for ((w, h, d) in devices) {
            val m = ScreenMetrics(w, h, d)
            assertEquals("lề = 6dp", 6f * d, m.marginPx(), 0.01f)
            val w150 = m.pointerWindowPx()
            assertTrue("ô không lớn hơn 130dp ($w150)", w150 <= (130f * d).toInt())
            assertTrue("ô đủ cho quầng sáng (>= 70dp)", w150 >= (70f * d).toInt())
            assertEquals("vùng chết = 1,5dp", 1.5f * d, m.deadZonePx(), 0.01f)
        }
    }

    /** Lề phải nhỏ hơn 2% cạnh ngắn, nếu không con trỏ "dừng trước mép" trên máy màn nhỏ. */
    @Test
    fun marginStaysTinyRelativeToScreen() {
        for ((w, h, d) in devices) {
            val m = ScreenMetrics(w, h, d)
            val ratio = m.marginPx() / m.shortSidePx
            assertTrue("lề/cạnh ngắn = $ratio trên ${w}x$h", ratio < 0.02f)
        }
    }

    @Test
    fun pointerReachesEveryEdgeOnAllResolutions() {
        for ((w, h, d) in devices) {
            val m = ScreenMetrics(w, h, d)
            val margin = m.marginPx()
            val (x0, y0) = PointerMapper.screenFromNormalized(0f, 0f, w.toFloat(), h.toFloat(), margin)
            val (x1, y1) = PointerMapper.screenFromNormalized(1f, 1f, w.toFloat(), h.toFloat(), margin)
            assertEquals(margin, x0, 0.01f)
            assertEquals(margin, y0, 0.01f)
            assertEquals(w - margin, x1, 0.01f)
            assertEquals(h - margin, y1, 0.01f)
        }
    }

    /** Ô lớp phủ không được chiếm quá 25% cạnh ngắn (máy nhỏ vẫn phải thấy con trỏ). */
    @Test
    fun pointerWindowFitsSmallScreens() {
        for ((w, h, d) in devices) {
            val m = ScreenMetrics(w, h, d)
            val ratio = m.pointerWindowPx().toFloat() / m.shortSidePx
            assertTrue("ô/cạnh ngắn = $ratio trên ${w}x$h", ratio < 0.25f)
        }
    }

    @Test
    fun orientationIsDetected() {
        assertFalse(ScreenMetrics(1200, 2670, 3f).isLandscape)
        assertTrue(ScreenMetrics(2560, 1600, 2f).isLandscape)
    }

    @Test
    fun sizeChangeIsDetectedForRotation() {
        val portrait = ScreenMetrics(1200, 2670, 3f)
        val landscape = ScreenMetrics(2670, 1200, 3f)
        assertTrue(portrait.isSameSizeAs(portrait))
        assertFalse(portrait.isSameSizeAs(landscape))
        assertFalse(portrait.isSameSizeAs(null))
    }

    @Test
    fun tinyScreenStillGetsUsableWindow() {
        val m = ScreenMetrics(320, 480, 1f)
        // 130dp bị chặn theo màn (22% của 320 = 70), nhưng vẫn đủ cho quầng sáng (≥ 70dp)
        assertEquals(70, m.pointerWindowPx())
        assertEquals(6f, m.marginPx(), 0.01f)          // 6dp × 1
    }
}
