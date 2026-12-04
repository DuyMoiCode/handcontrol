package vn.duymoicode.handcontrol.gesture

import kotlin.math.hypot
import vn.duymoicode.handcontrol.rust.RustBridge

/**
 * Nhận biết **bàn tay đang xoè** trước camera (lòng bàn tay hướng về máy, các ngón duỗi).
 *
 * Dùng cho chế độ chờ bằng cảm biến tiệm cận: khi cảm biến báo có vật ở gần, app mở camera và chỉ
 * kích hoạt con trỏ nếu thấy tay xoè — tránh việc túi/quần áo che cảm biến làm camera bật vô ích.
 *
 * Chỉ so sánh **tỉ lệ** trên cùng một bàn tay nên không phụ thuộc khoảng cách tuyệt đối; vẫn có
 * thêm điều kiện bề rộng lòng bàn tay tối thiểu để loại trường hợp tay quá xa.
 */
object OpenPalmDetector {

    /** Ngưỡng bề rộng lòng bàn tay (đơn vị toạ độ chuẩn hoá) để coi là tay đủ gần. */
    const val MIN_PALM_WIDTH = 0.055f

    /** Số ngón duỗi tối thiểu (trong 5: cái, trỏ, giữa, áp út, út). */
    const val MIN_EXTENDED = 4

    data class Result(
        val open: Boolean,
        val extended: Int,
        val palmWidth: Float,
        val spreadRatio: Float
    )

    /**
     * @param points mảng 42 số: [x0,y0, x1,y1, … x20,y20] theo chuẩn MediaPipe.
     */
    fun check(points: FloatArray?): Result {
        if (points == null || points.size < 42) return Result(false, 0, 0f, 0f)

        // Rust quyết định nhanh; nếu không có .so thì dùng bản Kotlin bên dưới.
        RustBridge.palmOpen(points)?.let { open -> return Result(open, 0, 0f, 0f) }

        fun x(i: Int) = points[i * 2]
        fun y(i: Int) = points[i * 2 + 1]
        fun dist(a: Int, b: Int) = hypot(x(a) - x(b), y(a) - y(b))

        val wrist = 0
        val palmWidth = dist(5, 17)                    // bề rộng đốt bàn tay
        if (palmWidth < MIN_PALM_WIDTH) return Result(false, 0, palmWidth, 0f)

        // Ngón duỗi khi đầu ngón xa cổ tay hơn khớp giữa, và xa khớp bàn tay hơn khớp giữa.
        fun extended(tip: Int, pip: Int, mcp: Int): Boolean =
            dist(wrist, tip) > dist(wrist, pip) * 1.08f && dist(mcp, tip) > dist(mcp, pip) * 1.15f

        var count = 0
        if (extended(8, 6, 5)) count++      // trỏ
        if (extended(12, 10, 9)) count++    // giữa
        if (extended(16, 14, 13)) count++   // áp út
        if (extended(20, 18, 17)) count++   // út
        // Ngón cái: đầu ngón xa khớp bàn tay của ngón út hơn hẳn khớp gốc ngón cái.
        if (dist(4, 17) > dist(2, 17) * 1.12f) count++

        // Xoè = khoảng cách đầu ngón trỏ ↔ út rộng so với lòng bàn tay.
        val spread = dist(8, 20) / palmWidth

        return Result(
            open = count >= MIN_EXTENDED && spread >= 1.05f,
            extended = count,
            palmWidth = palmWidth,
            spreadRatio = spread
        )
    }

    /** Xác nhận qua nhiều khung để một khung nhiễu không kích hoạt nhầm. */
    class Confirmer(private val needed: Int = 3) {
        private var streak = 0
        fun update(result: Result): Boolean {
            streak = if (result.open) streak + 1 else 0
            return streak >= needed
        }
        fun reset() { streak = 0 }
        val count: Int get() = streak
    }
}
