package vn.duymoicode.handcontrol.gesture

/** Trạng thái chạm ngón cái – ngón trỏ. */
enum class PinchState { IDLE, CANDIDATE, PRESSED }

/**
 * Cổng nhận chạm ngón (pinch) có **trễ** và **xác nhận nhiều khung**.
 *
 * - Tỉ lệ = `khoảng cách(đầu ngón cái, đầu ngón trỏ) / bề rộng lòng bàn tay` — không phụ thuộc
 *   khoảng cách tới camera.
 * - Vào "chạm" khi tỉ lệ ≤ [enterRatio] liên tiếp [confirmFrames] khung (chống nhiễu một khung).
 * - Nhả khi tỉ lệ > [releaseRatio] (rộng hơn ngưỡng vào → không nhấp nháy).
 *
 * Thuần Kotlin, test được trên JVM.
 */
class PinchGate(
    var enterRatio: Float = 0.30f,
    var releaseRatio: Float = 0.46f,
    private val confirmFrames: Int = 2
) {

    /** Kết quả một lần cập nhật. */
    data class Transition(
        val state: PinchState,
        /** true ở đúng khung mà chạm được xác nhận → dùng để bắn tap. */
        val pressedEdge: Boolean,
        /** true ở khung vừa nhả. */
        val releasedEdge: Boolean
    )

    var state: PinchState = PinchState.IDLE
        private set

    private var belowCount = 0

    fun update(ratio: Float): Transition {
        val wasPressed = state == PinchState.PRESSED
        val next: PinchState = when {
            state == PinchState.PRESSED -> {
                if (ratio > releaseRatio) {
                    belowCount = 0
                    PinchState.IDLE
                } else {
                    PinchState.PRESSED
                }
            }
            ratio <= enterRatio -> {
                belowCount++
                if (belowCount >= confirmFrames) PinchState.PRESSED else PinchState.CANDIDATE
            }
            else -> {
                belowCount = 0
                PinchState.IDLE
            }
        }
        state = next
        return Transition(
            state = next,
            pressedEdge = next == PinchState.PRESSED && !wasPressed,
            releasedEdge = wasPressed && next != PinchState.PRESSED
        )
    }

    fun reset() {
        state = PinchState.IDLE
        belowCount = 0
    }
}
