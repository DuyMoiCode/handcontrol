package vn.duymoicode.handcontrol.interaction

/**
 * Đường đi mẫu và phép ép toạ độ vào màn hình — thuần Kotlin, test được trên JVM.
 *
 * Phase 0 dùng để thử kéo liên tục; Phase 5–7 sẽ dùng lại cho việc nối điểm chạm của ngón tay.
 */
object DragPath {

    /**
     * Đường vuông khép kín quanh (cx, cy). 5 điểm → 4 đoạn, mỗi đoạn một lần `continueStroke`.
     * Điểm đầu trùng điểm cuối để chạm kết thúc đúng chỗ đã bắt đầu (dễ thấy trên màn hình).
     */
    fun square(cx: Float, cy: Float, radius: Float): List<Pair<Float, Float>> = listOf(
        cx - radius to cy - radius,
        cx + radius to cy - radius,
        cx + radius to cy + radius,
        cx - radius to cy + radius,
        cx - radius to cy - radius
    )

    /** Ép toạ độ nằm trong màn hình, chừa [margin] px mỗi cạnh. */
    fun clamp(x: Float, y: Float, width: Float, height: Float, margin: Float = 0f): Pair<Float, Float> {
        val minX = margin
        val maxX = (width - margin).coerceAtLeast(margin)
        val minY = margin
        val maxY = (height - margin).coerceAtLeast(margin)
        return x.coerceIn(minX, maxX) to y.coerceIn(minY, maxY)
    }

    /** Chia một đoạn thẳng thành [steps] điểm trung gian (kể cả hai đầu). */
    fun interpolate(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        steps: Int
    ): List<Pair<Float, Float>> {
        if (steps <= 0) return listOf(x0 to y0, x1 to y1)
        return (0..steps).map { index ->
            val t = index.toFloat() / steps
            (x0 + (x1 - x0) * t) to (y0 + (y1 - y0) * t)
        }
    }
}
