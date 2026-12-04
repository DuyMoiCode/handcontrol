package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.render.ViewMapper

/**
 * Chiếu toạ độ landmark lên view theo **FILL_CENTER** — đây chính là phần đã làm khung xương của
 * app trước khớp tay, và bản này dùng lại nguyên vẹn.
 *
 * Nếu tính sai (ví dụ lấy thẳng `x * viewWidth`), khung xương sẽ bị **giãn và lệch ngang** vì
 * preview 4:3 bị cắt hai bên khi nhét vào khung 3:4.
 */
class ViewMapperMappingTest {

    @Test
    fun fillCenterCropsSidesAndKeepsCentre() {
        // ảnh 4:3 (480×360) hiển thị trong khung 3:4 (900×1200)
        val layout = ViewMapper.layout(480, 360, 900f, 1200f)
        assertEquals(3.3333f, layout.scale, 0.001f)
        assertEquals(1600f, layout.displayedWidth, 0.5f)
        assertEquals(1200f, layout.displayedHeight, 0.5f)
        assertEquals(-350f, layout.offsetX, 0.5f)
        assertEquals(0f, layout.offsetY, 0.5f)

        // tâm ảnh → tâm khung
        assertEquals(450f, ViewMapper.viewX(layout, 0.5f, mirror = false), 0.5f)
        assertEquals(600f, ViewMapper.viewY(layout, 0.5f), 0.5f)

        // mép trái/phải ảnh nằm NGOÀI khung (bị cắt) — đúng bản chất FILL_CENTER
        assertTrue(ViewMapper.viewX(layout, 0f, mirror = false) < 0f)
        assertTrue(ViewMapper.viewX(layout, 1f, mirror = false) > 900f)
    }

    @Test
    fun mappingIsLinearBetweenImageEdges() {
        val layout = ViewMapper.layout(480, 360, 900f, 1200f)
        val left = ViewMapper.viewX(layout, 0.25f, mirror = false)
        val mid = ViewMapper.viewX(layout, 0.5f, mirror = false)
        val right = ViewMapper.viewX(layout, 0.75f, mirror = false)
        assertEquals(mid - left, right - mid, 0.5f)
        assertTrue("0,25 phải nằm bên trái tâm", left < mid)
    }

    @Test
    fun portraitImageInLandscapeViewCropsTopBottom() {
        // ảnh dọc 360×480 trong khung ngang 1200×900
        val layout = ViewMapper.layout(360, 480, 1200f, 900f)
        assertEquals(3.3333f, layout.scale, 0.001f)
        assertEquals(-350f, layout.offsetY, 1f)
        assertEquals(600f, ViewMapper.viewX(layout, 0.5f, mirror = false), 0.5f)
        assertEquals(450f, ViewMapper.viewY(layout, 0.5f), 0.5f)
    }

    @Test
    fun mirrorFlipsInsideTheView() {
        val layout = ViewMapper.layout(480, 360, 900f, 1200f)
        val plain = ViewMapper.viewX(layout, 0.2f, mirror = false)
        val mirrored = ViewMapper.viewX(layout, 0.2f, mirror = true)
        // lật quanh tâm view, không phải quanh ảnh
        assertEquals(900f - plain, mirrored, 0.5f)
    }
}
