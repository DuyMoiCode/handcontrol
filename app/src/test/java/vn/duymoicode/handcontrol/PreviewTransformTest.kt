package vn.duymoicode.handcontrol

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.duymoicode.handcontrol.interaction.PointerMapper
import vn.duymoicode.handcontrol.interaction.PreviewTransform

/**
 * Hướng khung hình và độ nhạy con trỏ.
 *
 * Bài học từ bản trước: preview của CameraX đã tự lật gương, app lật thêm lần nữa → hình và khung
 * xương lệch nhau ("camera bị ngược"). Nay chỉ còn **một** cờ, dùng cho cả hai lớp.
 */
class PreviewTransformTest {

    @Test
    fun defaultIsMirroredLikeSelfie() {
        val t = PreviewTransform(previewMirror = true, skeletonMirror = true, rotate180 = false)
        assertEquals(-1f, t.scaleX)
        assertEquals(1f, t.scaleY)
        // điểm ở 0,2 bên trái ảnh → hiện ở 0,8 bên phải khung (như soi gương)
        val (x, y) = t.mapLandmark(0.2f, 0.3f)
        assertEquals(0.8f, x, 0.0001f)
        assertEquals(0.3f, y, 0.0001f)
    }

    @Test
    fun withoutMirrorCoordinatesAreRaw() {
        val t = PreviewTransform(previewMirror = false, skeletonMirror = false, rotate180 = false)
        assertEquals(1f, t.scaleX)
        val (x, y) = t.mapLandmark(0.2f, 0.3f)
        assertEquals(0.2f, x, 0.0001f)
        assertEquals(0.3f, y, 0.0001f)
    }

    @Test
    fun rotate180OnRawPreviewRotatesThePicture() {
        // Ảnh gốc (chưa gương) bị ROM hiển thị lộn ngược → quay 180°: lật cả hai trục.
        val t = PreviewTransform(previewMirror = false, skeletonMirror = false, rotate180 = true)
        assertEquals(-1f, t.scaleX)
        assertEquals(-1f, t.scaleY)
        val (x, y) = t.mapLandmark(0.2f, 0.3f)
        assertEquals(0.8f, x, 0.0001f)
        assertEquals(0.7f, y, 0.0001f)
    }

    @Test
    fun rotateOnTopOfSelfieIsVerticalFlipOnly() {
        // Đã gương (selfie) rồi quay thêm 180° = lật dọc — đúng phép hợp của hai lần lật trục X.
        val t = PreviewTransform(previewMirror = true, skeletonMirror = true, rotate180 = true)
        assertEquals(1f, t.scaleX)
        assertEquals(-1f, t.scaleY)
        val (x, y) = t.mapLandmark(0.2f, 0.3f)
        assertEquals(0.2f, x, 0.0001f)
        assertEquals(0.7f, y, 0.0001f)
    }

    /**
     * Lỗi gặp trên máy: hình đúng chiều nhưng xương nằm ngược bên. Nguyên nhân là hướng của luồng
     * phân tích tuỳ ROM, không suy ra được từ tài liệu → phải có cờ lật xương **độc lập** với hình.
     */
    @Test
    fun skeletonMirrorIsIndependentFromPreviewMirror() {
        val t = PreviewTransform(previewMirror = true, skeletonMirror = false, rotate180 = false)
        // hình vẫn lật...
        assertEquals(-1f, t.scaleX)
        // ...nhưng xương đi theo toạ độ thô
        assertEquals(0.2f, t.mapLandmark(0.2f, 0.3f).first, 0.0001f)

        val flipped = PreviewTransform(previewMirror = true, skeletonMirror = true, rotate180 = false)
        assertEquals(-1f, flipped.scaleX)
        assertEquals(0.8f, flipped.mapLandmark(0.2f, 0.3f).first, 0.0001f)
    }

    @Test
    fun skeletonMappingFollowsItsOwnFlag() {
        listOf(true, false).forEach { skeleton ->
            listOf(true, false).forEach { rotate ->
                val t = PreviewTransform(
                    previewMirror = true,
                    skeletonMirror = skeleton,
                    rotate180 = rotate
                )
                val (x, _) = t.mapLandmark(0.25f, 0.5f)
                val flip = if (skeleton != rotate) true else false
                val expected = if (flip) 0.75f else 0.25f
                assertEquals("skeleton=$skeleton rotate=$rotate", expected, x, 0.0001f)
            }
        }
    }

    @Test
    fun sensitivityGainMapsToRegion() {
        assertEquals("1× đã co thêm 0,85 để bù việc tay không ra tới mép khung", 0.6375f, PointerMapper.regionForGain(1f), 0.0001f)
        assertEquals("2× nhạy gấp đôi → vùng một nửa", 0.31875f, PointerMapper.regionForGain(2f), 0.0001f)
        assertEquals("0,5× → phải vung rộng", 1f, PointerMapper.regionForGain(0.5f), 0.0001f)
        assertEquals("không cho vùng nhỏ hơn 20%", 0.2f, PointerMapper.regionForGain(4f), 0.0001f)
        assertEquals("không cho vượt cả khung", 1f, PointerMapper.regionForGain(0.2f), 0.0001f)
    }
}
