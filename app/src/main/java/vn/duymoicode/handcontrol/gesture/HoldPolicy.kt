package vn.duymoicode.handcontrol.gesture

/**
 * Chính sách an toàn cho một lần "giữ chạm" bằng `continueStroke`.
 *
 * Vì sao cần: một gesture có `willContinue = true` mà **không bao giờ được nối tiếp** sẽ giữ ngón
 * tay ảo ở trạng thái nhấn cho tới khi hệ thống tự huỷ (tới 60 giây) — trong khoảng đó màn hình
 * gần như không cảm ứng được. Đây là lỗi người dùng đã gặp, nên mọi lần giữ chạm phải có **phanh**.
 *
 * Ba luật, thuần toán để test được:
 * 1. **Quá hạn cứng** — giữ quá [maxHoldMs] thì buộc nhả (người dùng chạm lại nếu muốn kéo tiếp).
 * 2. **Đứng hình** — đang chờ hệ thống xác nhận một đoạn quá [stallMs] thì buộc nhả.
 * 3. **Rảnh tay** — không có cập nhật vị trí mới trong [idleMs] cũng buộc nhả (tay đã dừng/đi khỏi).
 */
data class HoldPolicy(
    val maxHoldMs: Long = 5_000L,
    val stallMs: Long = 450L,
    val idleMs: Long = 2_500L
) {
    /** Lý do cần đóng, hoặc `null` nếu còn được phép giữ. */
    fun shouldClose(
        nowMs: Long,
        startedAtMs: Long,
        lastDispatchAtMs: Long,
        lastMoveAtMs: Long,
        inFlight: Boolean
    ): Reason? {
        if (startedAtMs <= 0L) return null
        if (nowMs - startedAtMs >= maxHoldMs) return Reason.MAX_HOLD
        if (inFlight && nowMs - lastDispatchAtMs >= stallMs) return Reason.STALLED
        if (!inFlight && nowMs - lastMoveAtMs >= idleMs) return Reason.IDLE
        return null
    }

    enum class Reason { MAX_HOLD, STALLED, IDLE }
}
