package vn.duymoicode.handcontrol.gesture

/**
 * Nhịp gửi các đoạn của một cú kéo liên tục.
 *
 * Điều kiện để app phía dưới thấy **một** đường kéo: đoạn kế phải được gửi **trước khi** đoạn hiện
 * tại hết hạn ([LEAD_MS] > 0). Nếu gửi sau khi đoạn trước chạy xong, mỗi đoạn thành một cú kéo rời
 * — đúng hiện tượng "nhiều đường kéo, kiểu nhấn nhả liên tục".
 */
object DragTimeline {

    /** Độ dài mỗi đoạn kéo (ms). */
    const val CHUNK_MS = 100L

    /** Gửi đoạn kế sớm chừng này trước khi đoạn hiện tại hết hạn (ms). */
    const val LEAD_MS = 45L

    /** Đoạn đóng cuối cùng (ms) — ngắn để nhả dứt khoát. */
    const val FINAL_MS = 20L

    /** Thời điểm gửi đoạn kế, tính từ lúc đoạn hiện tại bắt đầu. */
    val nextDispatchDelayMs: Long get() = CHUNK_MS - LEAD_MS

    /** true nếu lịch gửi không tạo khoảng trống giữa hai đoạn. */
    val hasNoGap: Boolean get() = LEAD_MS > 0L && nextDispatchDelayMs > 0L
}
