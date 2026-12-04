package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.duymoicode.handcontrol.camera.FrameTransform

/**
 * Cỡ ảnh đưa vào model.
 *
 * `FrameTransform.plan` nhận cỡ đích theo hệ **trước khi xoay** rồi hoán đổi khi xoay 90/270.
 * Truyền sai hệ sẽ ra ảnh sai tỉ lệ → landmark lệch khỏi tay (lỗi đã gặp trên máy).
 */
class FrameTransformAspectTest {

    @Test
    fun portraitRotationYieldsPortraitBitmap() {
        // camera 640×480 ngang, máy dọc → xoay 90°, đích truyền (480, 360)
        val plan = FrameTransform.plan(
            sourceWidth = 640, sourceHeight = 480,
            rotationDegrees = 90,
            targetWidth = 480, targetHeight = 360
        )
        assertEquals("ảnh ra phải là 360×480 (dọc)", 360, plan.outWidth)
        assertEquals(480, plan.outHeight)
        // ảnh nguồn sau xoay là 480×640 → scale 0,75 lấp đầy khít, không có viền
        assertEquals(0.75f, plan.scale, 0.001f)
    }

    @Test
    fun landscapeRotationKeepsLandscapeBitmap() {
        val plan = FrameTransform.plan(
            sourceWidth = 640, sourceHeight = 480,
            rotationDegrees = 0,
            targetWidth = 480, targetHeight = 360
        )
        assertEquals(480, plan.outWidth)
        assertEquals(360, plan.outHeight)
        assertEquals(0.75f, plan.scale, 0.001f)
    }

    @Test
    fun upsideDownRotationStaysLandscape() {
        val plan = FrameTransform.plan(640, 480, 180, 480, 360)
        assertEquals(480, plan.outWidth)
        assertEquals(360, plan.outHeight)
        assertEquals(0.75f, plan.scale, 0.001f)
    }

    @Test
    fun rotatedNinetyDegreesIsNotTheSameAsPassingSwappedTargets() {
        // Truyền (360, 480) khi máy dọc → ảnh ra NGANG: đây chính là lỗi cũ.
        val wrong = FrameTransform.plan(640, 480, 90, targetWidth = 360, targetHeight = 480)
        assertEquals(480, wrong.outWidth)
        assertEquals(360, wrong.outHeight)
        // và nội dung bị thu nhỏ chỉ còn 56% khung → landmark lệch
        assertEquals(0.5625f, wrong.scale, 0.001f)
    }
}
