package vn.duymoicode.handcontrol.interaction

import kotlin.math.max
import kotlin.math.min

/**
 * Kích thước màn hình + mật độ điểm ảnh, quy đổi mọi con số "vật lý" về pixel của máy đang chạy.
 *
 * Vì sao cần: trước đây một số ngưỡng nằm thẳng bằng **pixel** (lề con trỏ, vùng chết chống rung,
 * tốc độ tối đa của bộ lọc, cạnh ô lớp phủ). Trên máy 720p các số đó quá lớn, trên 1440p lại quá
 * nhỏ — cùng một ngón tay nhưng cảm giác rất khác nhau. Giờ mọi thứ suy ra từ **dp × density**.
 */
data class ScreenMetrics(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float
) {

    val isLandscape: Boolean get() = widthPx > heightPx

    /** Cạnh ngắn/lớn, dùng cho các phép cần biết "màn to hay nhỏ". */
    val shortSidePx: Int get() = min(widthPx, heightPx).coerceAtLeast(1)
    val longSidePx: Int get() = max(widthPx, heightPx).coerceAtLeast(1)

    /** Lề an toàn: đủ để đầu ngón tay ảo không bị cắt nhưng vẫn chạm được sát mép. */
    fun marginPx(): Float = MARGIN_DP * density

    /**
     * Cạnh ô vuông của lớp phủ con trỏ.
     *
     * Có **chặn theo màn hình**: máy 720p mà dùng 130 dp thì ô chiếm 36% cạnh ngắn (quá to và dễ
     * đè lên nội dung). Giới hạn 22% cạnh ngắn, nhưng luôn đủ chỗ cho quầng sáng (≥ 2 lần bán kính).
     */
    fun pointerWindowPx(): Int {
        val ideal = POINTER_WINDOW_DP * density
        val maxByScreen = shortSidePx * MAX_WINDOW_SCREEN_RATIO
        val minForGlow = MIN_WINDOW_DP * density
        return ideal.coerceAtMost(maxByScreen).coerceAtLeast(minForGlow).toInt().coerceAtLeast(1)
    }

    /** Vùng chết chống rung (tay run nhỏ hơn mức này thì con trỏ không nhích). */
    fun deadZonePx(): Float = DEAD_ZONE_DP * density

    /** Tốc độ mà bộ lọc đạt độ bám tối đa — tính theo dp/giây để không phụ thuộc độ phân giải. */
    fun maxTrackingSpeedPxPerSec(): Float = MAX_TRACK_SPEED_DP_PER_SEC * density

    /** Trung điểm màn hình, dùng khi cần đặt con trỏ vào giữa (ví dụ reset). */
    fun centerX(): Float = widthPx / 2f
    fun centerY(): Float = heightPx / 2f

    /** Kích thước đã đổi (xoay máy) → cần đọc lại toạ độ. */
    fun isSameSizeAs(other: ScreenMetrics?): Boolean =
        other != null && other.widthPx == widthPx && other.heightPx == heightPx

    companion object {
        /** Lề mép màn hình (dp). */
        const val MARGIN_DP = 6f

        /** Cạnh ô lớp phủ (dp) — nhỏ để không thể chặn cảm ứng toàn màn hình. */
        const val POINTER_WINDOW_DP = 130f

        /** Vùng chết chống rung (dp). */
        const val DEAD_ZONE_DP = 1.5f

        /** Mốc tốc độ tay để bộ lọc bám tối đa (dp/giây). */
        const val MAX_TRACK_SPEED_DP_PER_SEC = 170f

        /** Tỉ lệ tối đa của ô lớp phủ so với cạnh ngắn màn hình. */
        private const val MAX_WINDOW_SCREEN_RATIO = 0.22f

        /** Cạnh tối thiểu để quầng sáng không bị cắt (2 × bán kính 34 dp + lề). */
        private const val MIN_WINDOW_DP = 70f
    }
}
