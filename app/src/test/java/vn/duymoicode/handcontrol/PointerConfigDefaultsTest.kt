package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.settings.PointerConfig

/**
 * Khoá mặc định hướng khung hình: phần lớn ROM (Xiaomi/HyperOS) trả luồng phân tích
 * ngược nên gương + lật xương BẬT sẵn, còn quay 180° TẮT.
 */
class PointerConfigDefaultsTest {

    @Test
    fun defaultsMatchXiaomiOrientation() {
        val c = PointerConfig()
        assertTrue("gương hình phải bật mặc định", c.mirrorPreview)
        assertTrue("lật khung xương phải bật mặc định", c.mirrorSkeleton)
        assertFalse("quay 180° phải tắt mặc định", c.rotate180)
    }

    @Test
    fun defaultsKeepPointerUsableOutOfTheBox() {
        val c = PointerConfig()
        assertTrue("chạm phải bật mặc định", c.touchEnabled)
        assertEquals(1f, c.gain, 0.0001f)
        assertEquals(0.30f, c.pinchEnter, 0.0001f)
        assertEquals(1.6f, c.dragGain, 0.0001f)
    }
}
