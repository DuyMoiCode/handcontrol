package vn.duymoicode.handcontrol.gesture

/**
 * Chốt trạng thái "gần" cho cảm biến tiệm cận.
 *
 * Hai chế độ, vì trên thực tế có hai loại cảm biến khác hẳn nhau:
 *
 * 1. **Đo khoảng cách** (dải đo lớn, ví dụ 10–100 cm): dùng trễ — vào "gần" khi ≤ [nearCm],
 *    chỉ nhả khi > [farCm]. Nhờ vậy tay lơ lửng quanh ngưỡng không làm bật/tắt liên tục.
 * 2. **Nhị phân** (dải đo ≤ 6 cm — đa số điện thoại): chỉ có hai giá trị 0 và `maxRange`.
 *    Khi đó "gần" = giá trị < nửa dải đo; **không** áp trễ bằng cm vì `maxRange` có thể nhỏ hơn
 *    [farCm] và sẽ không bao giờ nhả.
 *
 * Thuần Kotlin, không phụ thuộc Android → test được trên JVM.
 */
class ProximityLatch(
    private val nearCm: Float = 5f,
    private val farCm: Float = 8f
) {

    var near: Boolean = false
        private set

    /** true nếu lần cập nhật này **đổi** trạng thái. */
    fun update(distanceCm: Float, maxRangeCm: Float = Float.MAX_VALUE): Boolean {
        val next = if (isBinary(maxRangeCm)) {
            distanceCm < maxRangeCm * 0.5f
        } else {
            if (near) distanceCm <= farCm else distanceCm <= nearCm
        }
        val changed = next != near
        near = next
        return changed
    }

    fun reset() {
        near = false
    }

    companion object {
        /**
         * Cảm biến "nhị phân": dải đo rất nhỏ (0–6 cm), thực chất chỉ báo có vật cản hay không.
         * Với loại này **không** thể dùng khoảng cách để quyết định kích hoạt cử chỉ.
         */
        fun isBinary(maxRangeCm: Float): Boolean = maxRangeCm <= 6f
    }
}
