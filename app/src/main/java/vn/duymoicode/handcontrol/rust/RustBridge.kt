package vn.duymoicode.handcontrol.rust

/**
 * Cầu nối tới nhân Rust (`libhandcontrol_core.so`).
 *
 * Mọi hàm đều **có bản Kotlin dự phòng**: nếu `.so` không nạp được (máy khác ABI,
 * bản build không kèm Rust, hoặc test JVM) thì `available = false` và app dùng
 * đường Kotlin như trước — không crash, không đổi hành vi.
 */
object RustBridge {

    /** true khi thư viện Rust nạp thành công. */
    val available: Boolean by lazy {
        runCatching {
            System.loadLibrary("handcontrol_core")
            true
        }.getOrDefault(false)
    }

    private external fun nativeYuvToArgb(
        y: ByteArray, yStride: Int,
        u: ByteArray, uStride: Int, uPixelStride: Int,
        v: ByteArray, vStride: Int, vPixelStride: Int,
        width: Int, height: Int,
        out: IntArray
    ): Int

    private external fun nativePointer(points: FloatArray, out: FloatArray): Boolean

    private external fun nativePalmOpen(points: FloatArray): Boolean

    /**
     * Chuyển YUV_420_888 → ARGB vào [out] (dùng lại giữa các khung).
     * @return true nếu Rust đã xử lý xong.
     */
    fun yuvToArgb(
        y: ByteArray, yStride: Int,
        u: ByteArray, uStride: Int, uPixelStride: Int,
        v: ByteArray, vStride: Int, vPixelStride: Int,
        width: Int, height: Int,
        out: IntArray
    ): Boolean {
        if (!available) return false
        if (out.size < width * height) return false
        return runCatching {
            nativeYuvToArgb(
                y, yStride, u, uStride, uPixelStride, v, vStride, vPixelStride,
                width, height, out
            ) == width * height
        }.getOrDefault(false)
    }

    /**
     * Tính vị trí con trỏ + 4 tỉ lệ khép ngón.
     * out = [x, y, index, middle, ring, pinky]
     */
    fun pointer(points: FloatArray, out: FloatArray): Boolean {
        if (!available || points.size < 42 || out.size < 6) return false
        return runCatching { nativePointer(points, out) }.getOrDefault(false)
    }

    /** Nhận biết bàn tay xoè; null = không có Rust để trả lời. */
    fun palmOpen(points: FloatArray): Boolean? {
        if (!available || points.size < 42) return null
        return runCatching { nativePalmOpen(points) }.getOrNull()
    }
}
