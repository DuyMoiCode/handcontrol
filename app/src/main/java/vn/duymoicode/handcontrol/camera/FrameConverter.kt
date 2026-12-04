package vn.duymoicode.handcontrol.camera

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.camera.core.ImageProxy
import vn.duymoicode.handcontrol.rust.RustBridge

/**
 * Đổi khung hình CameraX thành Bitmap **đã xoay thẳng và thu nhỏ** đúng cỡ muốn đưa vào MediaPipe.
 *
 * Luồng camera dùng `YUV_420_888` (định dạng gốc, tốc độ cao nhất của cảm biến); với YUV thì
 * chuyển bằng `ImageProxy.toBitmap()` của CameraX. Đường RGBA vẫn giữ cho máy trả RGBA.
 *
 * Vì sao tự thu nhỏ: CameraX chỉ trả về vài cỡ cố định (640×480, 1280×720, 1920×1080…), nên
 * "chọn 640×360" bằng ResolutionStrategy thực chất vẫn ra 1280×720 — đúng lỗi người dùng gặp.
 * Ở đây luồng camera cố định 1280×720, còn cỡ xử lý do app tự quyết: ảnh nhỏ hơn = copy ít hơn,
 * upload lên GPU ít hơn, model chạy nhanh hơn.
 *
 * Bitmap được tái dùng; xoay và thu nhỏ làm trong **một** lần vẽ.
 */
class FrameConverter {

    private var source: Bitmap? = null
    private var upright: Bitmap? = null
    private var sourceWidth = 0
    private var sourceHeight = 0

    private val matrix = Matrix()
    // Xoay 90/270 là bước nguyên khối → không cần nội suy, tắt lọc cho nhanh
    private val paint = Paint()
    private val srcRect = Rect()
    private val dstRect = RectF()

    /**
     * @return bitmap đã xoay thẳng, kích thước đúng [targetWidth]×[targetHeight] (hệ ngang);
     *         hợp lệ cho tới lần gọi [convert] tiếp theo.
     */
    fun convert(image: ImageProxy, targetWidth: Int, targetHeight: Int): Bitmap {
        val width = image.width
        val height = image.height
        val usable = image.format == android.graphics.PixelFormat.RGBA_8888

        val src: Bitmap
        if (usable) {
            val plane = image.planes[0]
            val rowStride = plane.rowStride
            val paddedWidth = if (rowStride >= width * 4 && rowStride % 4 == 0) rowStride / 4 else width
            val reusable = ensureSource(paddedWidth, height)
            val buffer = plane.buffer
            buffer.rewind()
            if (paddedWidth == width) {
                reusable.copyPixelsFromBuffer(buffer)
            } else {
                copyRows(buffer, reusable, width, height, rowStride)
            }
            src = reusable
        } else {
            // YUV_420_888: ưu tiên nhân Rust (nhanh hơn toBitmap, tái dùng buffer);
            // nếu không có .so thì quay về CameraX toBitmap như cũ.
            src = convertWithRust(image, width, height) ?: image.toBitmap()
        }

        val plan = FrameTransform.plan(
            sourceWidth = width,
            sourceHeight = height,
            rotationDegrees = image.imageInfo.rotationDegrees,
            targetWidth = targetWidth,
            targetHeight = targetHeight
        )

        val dst = ensureUpright(plan.outWidth, plan.outHeight)
        val canvas = Canvas(dst)
        if (src !== upright && src !== source) canvas.drawColor(Color.BLACK)

        canvas.concat(FrameTransform.matrixFor(plan, width, height, matrix))
        srcRect.set(0, 0, width, height)
        dstRect.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawBitmap(src, srcRect, dstRect, paint)

        if (src !== source && src !== upright) src.recycle()
        return dst
    }

    private var yBytes = ByteArray(0)
    private var uBytes = ByteArray(0)
    private var vBytes = ByteArray(0)
    private var argb = IntArray(0)

    /** YUV_420_888 → ARGB bằng Rust; null nếu không khả dụng. */
    private fun convertWithRust(image: ImageProxy, width: Int, height: Int): Bitmap? {
        if (!RustBridge.available) return null
        val planes = image.planes
        if (planes.size < 3) return null
        val yp = planes[0]
        val up = planes[1]
        val vp = planes[2]
        val yBuf = yp.buffer
        val uBuf = up.buffer
        val vBuf = vp.buffer
        yBuf.rewind(); uBuf.rewind(); vBuf.rewind()
        val yLen = yBuf.remaining()
        val uLen = uBuf.remaining()
        val vLen = vBuf.remaining()
        if (yLen <= 0 || uLen <= 0 || vLen <= 0) return null
        if (yBytes.size < yLen) yBytes = ByteArray(yLen)
        if (uBytes.size < uLen) uBytes = ByteArray(uLen)
        if (vBytes.size < vLen) vBytes = ByteArray(vLen)
        yBuf.get(yBytes, 0, yLen)
        uBuf.get(uBytes, 0, uLen)
        vBuf.get(vBytes, 0, vLen)
        val need = width * height
        if (argb.size < need) argb = IntArray(need)
        val ok = RustBridge.yuvToArgb(
            y = yBytes, yStride = yp.rowStride,
            u = uBytes, uStride = up.rowStride, uPixelStride = up.pixelStride,
            v = vBytes, vStride = vp.rowStride, vPixelStride = vp.pixelStride,
            width = width, height = height, out = argb
        )
        if (!ok) return null
        val reusable = ensureSource(width, height)
        reusable.setPixels(argb, 0, width, 0, 0, width, height)
        return reusable
    }

    private fun ensureSource(width: Int, height: Int): Bitmap {
        val existing = source
        if (existing != null && sourceWidth == width && sourceHeight == height && !existing.isRecycled) {
            return existing
        }
        existing?.recycle()
        sourceWidth = width
        sourceHeight = height
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { source = it }
    }

    private fun ensureUpright(width: Int, height: Int): Bitmap {
        val existing = upright
        if (existing != null && existing.width == width && existing.height == height && !existing.isRecycled) {
            return existing
        }
        existing?.recycle()
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { upright = it }
    }

    /** Hàng có padding: copy từng hàng vào mảng int rồi đẩy vào bitmap. */
    private fun copyRows(
        buffer: java.nio.ByteBuffer,
        dst: Bitmap,
        width: Int,
        height: Int,
        rowStride: Int
    ) {
        val rowInts = rowStride / 4
        val sourceInts = buffer.asIntBuffer()
        val row = IntArray(rowInts)
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            sourceInts.position(y * rowInts)
            sourceInts.get(row, 0, minOf(width, rowInts))
            System.arraycopy(row, 0, pixels, y * width, width)
        }
        dst.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    fun release() {
        source?.recycle()
        upright?.recycle()
        source = null
        upright = null
        sourceWidth = 0
        sourceHeight = 0
    }
}
