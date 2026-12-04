package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.duymoicode.handcontrol.interaction.PointerMapper
import vn.duymoicode.handcontrol.interaction.PointerSmoother

/**
 * Đổi toạ độ bàn tay → màn hình. Sai ở đây thì con trỏ chạy ngược hoặc lệch nửa màn hình,
 * nên test kỹ từng bước: xoay → lật gương → co vùng → ép biên → làm mượt.
 */
class PointerMapperTest {

    @Test
    fun uprightHandlesAllRotations() {
        assertEquals(0.2f to 0.3f, PointerMapper.upright(0.2f, 0.3f, 0))
        assertEquals(0.7f to 0.2f, PointerMapper.upright(0.2f, 0.3f, 90))
        assertEquals(0.8f to 0.7f, PointerMapper.upright(0.2f, 0.3f, 180))
        assertEquals(0.3f to 0.8f, PointerMapper.upright(0.2f, 0.3f, 270))
        // góc âm / lớn hơn 360 vẫn đúng
        assertEquals(0.7f to 0.2f, PointerMapper.upright(0.2f, 0.3f, 450))
        assertEquals(0.2f to 0.3f, PointerMapper.upright(0.2f, 0.3f, -360))
    }

    @Test
    fun mirrorFlipsOnlyHorizontal() {
        assertEquals(0.8f, PointerMapper.mirrorU(0.2f, true), 0.0001f)
        assertEquals(0.2f, PointerMapper.mirrorU(0.2f, false), 0.0001f)
    }

    @Test
    fun toScreenMapsRegionAndClamps() {
        // region = 1 → ánh xạ tuyến tính toàn khung
        val full = PointerMapper.toScreen(0.5f, 0.25f, 1000f, 2000f, region = 1f)
        assertEquals(500f, full.first, 0.5f)
        assertEquals(500f, full.second, 0.5f)

        // region = 0.6: biên vùng (0.2 .. 0.8) thành biên màn hình
        val edgeLow = PointerMapper.toScreen(0.2f, 0.2f, 1000f, 2000f, region = 0.6f)
        assertEquals(0f, edgeLow.first, 0.5f)
        assertEquals(0f, edgeLow.second, 0.5f)
        val edgeHigh = PointerMapper.toScreen(0.8f, 0.8f, 1000f, 2000f, region = 0.6f)
        assertEquals(1000f, edgeHigh.first, 0.5f)
        assertEquals(2000f, edgeHigh.second, 0.5f)

        // ngoài vùng → ép vào biên, không âm không tràn
        val outside = PointerMapper.toScreen(0.05f, 0.99f, 1000f, 2000f, region = 0.6f)
        assertEquals(0f, outside.first, 0.5f)
        assertEquals(2000f, outside.second, 0.5f)

        // margin giữ con trỏ cách mép
        val withMargin = PointerMapper.toScreen(0f, 0f, 1000f, 2000f, region = 1f, margin = 28f)
        assertEquals(28f, withMargin.first, 0.5f)
        assertEquals(28f, withMargin.second, 0.5f)
    }

    @Test
    fun landmarkToScreenIsMirroredOnFrontCamera() {
        // tay ở 0.8 (bên phải ảnh) với camera trước → phải ra bên TRÁI màn hình khi lật gương,
        // và ngược lại; đây là điều làm "tay sang phải → con trỏ sang phải" hoạt động.
        val (x1, _) = PointerMapper.landmarkToScreen(
            x = 0.8f, y = 0.5f, rotationDegrees = 0, mirrored = true,
            widthPx = 1000f, heightPx = 2000f, region = 1f
        )
        val (x2, _) = PointerMapper.landmarkToScreen(
            x = 0.2f, y = 0.5f, rotationDegrees = 0, mirrored = true,
            widthPx = 1000f, heightPx = 2000f, region = 1f
        )
        assertEquals(200f, x1, 1f)
        assertEquals(800f, x2, 1f)
        assertTrue("ảnh bên phải phải ra bên trái khi gương", x1 < x2)
    }

    @Test
    fun smootherAcceptsFirstPositionAndIgnoresJitter() {
        val smoother = PointerSmoother(minAlpha = 0.16f, maxAlpha = 0.55f, deadZonePx = 1.5f)
        assertFalse(smoother.hasPosition)
        val first = smoother.update(500f, 500f, 0L)
        assertEquals(500f, first.first, 0.01f)
        assertTrue(smoother.hasPosition)

        // rung 1 px < vùng chết → giữ nguyên, không giật
        val jitter = smoother.update(501f, 501f, 16L)
        assertEquals(500f, jitter.first, 0.01f)
        assertEquals(500f, jitter.second, 0.01f)
    }

    @Test
    fun smootherMovesFasterWhenHandMovesFast() {
        // Chậm: 5 px trong 16 ms → bước nhỏ (khử rung)
        val slow = PointerSmoother()
        slow.update(0f, 0f, 0L)
        val slowStep = slow.update(5f, 0f, 16L).first

        // Nhanh: 200 px trong 16 ms → bước lớn hơn nhiều (bám tay)
        val fast = PointerSmoother()
        fast.update(0f, 0f, 0L)
        val fastStep = fast.update(200f, 0f, 16L).first

        assertTrue("bước khi đi nhanh phải lớn hơn khi đi chậm", fastStep > slowStep)
        assertTrue("vẫn phải là lọc (không nhảy thẳng tới đích)", fastStep < 200f)
    }

    @Test
    fun smootherResetsCleanly() {
        val smoother = PointerSmoother()
        smoother.update(500f, 500f, 0L)
        smoother.reset()
        assertFalse(smoother.hasPosition)
        assertEquals(100f, smoother.update(100f, 100f, 0L).first, 0.01f)
    }

    /**
     * Hệ số kéo: cuộn bằng quãng tay ngắn vẫn đi xa, nhưng **điểm chạm đầu tiên không bị nhảy**.
     */
    @Test
    fun dragGainKeepsAnchorAndAmplifiesMovement() {
        // 1× = đúng vị trí tay
        val plain = PointerMapper.applyDragGain(500f, 800f, 540f, 900f, 1f, 1080f, 2400f)
        assertEquals(540f, plain.first, 0.01f)
        assertEquals(900f, plain.second, 0.01f)

        // 2× = quãng đi gấp đôi, tính từ điểm nhấn
        val doubled = PointerMapper.applyDragGain(500f, 800f, 540f, 900f, 2f, 1080f, 2400f)
        assertEquals(580f, doubled.first, 0.01f)
        assertEquals(1000f, doubled.second, 0.01f)

        // ngay tại điểm nhấn thì mọi hệ số đều cho đúng điểm đó (không nhảy khi bắt đầu giữ)
        val atAnchor = PointerMapper.applyDragGain(500f, 800f, 500f, 800f, 2.5f, 1080f, 2400f)
        assertEquals(500f, atAnchor.first, 0.01f)
        assertEquals(800f, atAnchor.second, 0.01f)

        // không bao giờ ra ngoài màn hình
        val clamped = PointerMapper.applyDragGain(500f, 800f, 2000f, 4000f, 3f, 1080f, 2400f)
        assertEquals(1080f, clamped.first, 0.01f)
        assertEquals(2400f, clamped.second, 0.01f)
    }

    /** Con trỏ phải ra tới sát mép màn hình (trước đây dùng FILL_CENTER nên kẹt ở giữa). */
    @Test
    fun pointerReachesScreenEdges() {
        val (x0, y0) = PointerMapper.screenFromNormalized(0f, 0f, 1200f, 2670f, 18f)
        assertEquals(18f, x0, 0.01f)
        assertEquals(18f, y0, 0.01f)
        val (x1, y1) = PointerMapper.screenFromNormalized(1f, 1f, 1200f, 2670f, 18f)
        assertEquals(1182f, x1, 0.01f)
        assertEquals(2652f, y1, 0.01f)
        val (xm, ym) = PointerMapper.screenFromNormalized(0.5f, 0.5f, 1200f, 2670f, 18f)
        assertEquals(600f, xm, 0.01f)
        assertEquals(1335f, ym, 0.01f)
    }

    @Test
    fun pointerMappingClampsOutOfRangeValues() {
        val (x, y) = PointerMapper.screenFromNormalized(-1f, 2f, 1200f, 2670f, 18f)
        assertEquals(18f, x, 0.01f)
        assertEquals(2652f, y, 0.01f)
    }
}
