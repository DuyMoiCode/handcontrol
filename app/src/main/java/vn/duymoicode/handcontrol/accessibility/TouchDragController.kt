package vn.duymoicode.handcontrol.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.gesture.DragTimeline
import vn.duymoicode.handcontrol.gesture.HoldPolicy

/**
 * Giữ **một** lần chạm liên tục để kéo/thả, dựng trên `dispatchGesture` + `continueStroke`.
 *
 * Điểm quan trọng để không bị "nhiều đường kéo rời nhau": đoạn kế được **gửi trước khi đoạn hiện
 * tại kết thúc** ([CHUNK_MS] − [LEAD_MS]), nên hệ thống luôn có sẵn đoạn nối và coi đó là **một**
 * cú chạm liên tục. Nếu đợi đoạn trước chạy xong mới gửi (cách cũ), mỗi đoạn thành một cú kéo riêng
 * — đúng hiện tượng người dùng thấy.
 *
 * An toàn: watchdog theo [HoldPolicy] (quá hạn / đứng hình / rảnh tay → buộc nhả) và **luôn** gửi
 * đoạn đóng `willContinue = false` khi nhả, huỷ, mất tay, tắt service, màn hình tắt.
 */
class TouchDragController(
    private val service: AccessibilityService,
    private val policy: HoldPolicy = HoldPolicy()
) {

    private val main = Handler(Looper.getMainLooper())

    private var down = false
    private var stroke: GestureDescription.StrokeDescription? = null

    private var currentX = 0f
    private var currentY = 0f
    private var targetX = 0f
    private var targetY = 0f
    private var startedAt = 0L
    private var lastDispatchAt = 0L
    private var lastMoveAt = 0L
    private var chunks = 0
    private var pendingRelease = false
    private var movedPx = 0f
    private var pumping = false
    /** true = gửi đoạn kế trước khi đoạn hiện tại hết hạn (cú kéo liền). Tự tắt nếu API từ chối. */
    private var dispatchAhead = true
    private var fallbackLogged = false

    val isDown: Boolean get() = down
    val travelledPx: Float get() = movedPx

    private val pumpRunnable = object : Runnable {
        override fun run() {
            pumping = false
            if (!down) return
            if (pendingRelease) {
                finish()
                return
            }
            pump()
        }
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (!down) return
            val now = SystemClock.uptimeMillis()
            val reason = policy.shouldClose(now, startedAt, lastDispatchAt, lastMoveAt, inFlight = false)
            if (reason != null) {
                DiagnosticLogger.log("TOUCH", "TỰ NHẢ (an toàn)", "lý do: $reason")
                forceClose(reason.name)
                return
            }
            main.postDelayed(this, WATCHDOG_MS)
        }
    }

    init {
        lastActive = this
    }

    fun down(x: Float, y: Float, onResult: (Boolean) -> Unit = {}) {
        if (down) {
            move(x, y)
            onResult(true)
            return
        }
        down = true
        pendingRelease = false
        pumping = false
        currentX = x
        currentY = y
        targetX = x
        targetY = y
        val now = SystemClock.uptimeMillis()
        startedAt = now
        lastDispatchAt = now
        lastMoveAt = now
        chunks = 0
        movedPx = 0f

        val path = Path().apply { moveTo(x, y) }
        val first = GestureDescription.StrokeDescription(path, 0L, CHUNK_MS, true)
        stroke = first
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, WATCHDOG_MS)
        dispatch(first) { ok ->
            if (!ok) {
                forceClose("đoạn đầu bị huỷ")
                onResult(false)
                return@dispatch
            }
            onResult(true)
            schedulePump()
        }
    }

    fun move(x: Float, y: Float) {
        if (!down) return
        movedPx += kotlin.math.hypot(x - targetX, y - targetY)
        targetX = x
        targetY = y
        lastMoveAt = SystemClock.uptimeMillis()
    }

    fun release(onDone: (Long) -> Unit = {}) {
        if (!down) {
            onDone(0)
            return
        }
        pendingRelease = true
        val held = SystemClock.uptimeMillis() - startedAt
        // Gửi đoạn đóng ngay: nó xếp sau đoạn đang chạy nên cú chạm kết thúc liền mạch.
        finish()
        onDone(held)
    }

    fun abort(reason: String, onClosed: () -> Unit = {}) {
        if (!down) {
            if (lastActive === this) lastActive = null
            onClosed()
            return
        }
        DiagnosticLogger.log("TOUCH", "huỷ cú chạm → nhả", reason)
        pendingRelease = true
        finish()
        onClosed()
    }

    /** Gửi đoạn kế **trước** khi đoạn hiện tại hết hạn để hệ thống nối liền. */
    private fun schedulePump() {
        if (!down || pendingRelease) return
        main.removeCallbacks(pumpRunnable)
        val delay = if (dispatchAhead) {
            (CHUNK_MS - LEAD_MS).coerceAtLeast(30L)
        } else {
            (CHUNK_MS + 20L)
        }
        main.postDelayed(pumpRunnable, delay)
    }

    private fun pump() {
        if (!down || pendingRelease) return
        val previous = stroke
        if (previous == null) {
            forceClose("mất stroke")
            return
        }
        val fromX = currentX
        val fromY = currentY
        val toX = targetX
        val toY = targetY
        val path = Path().apply {
            moveTo(fromX, fromY)
            lineTo(toX, toY)
        }
        val continued = runCatching { previous.continueStroke(path, 0L, CHUNK_MS, true) }.getOrNull()
        if (continued == null) {
            if (dispatchAhead) {
                // Một số ROM không cho nối trước khi đoạn hiện tại chạy xong → chuyển sang nối
                // sau khi xong (cú kéo vẫn liền, chỉ có thể thấy điểm nối rõ hơn).
                dispatchAhead = false
                if (!fallbackLogged) {
                    fallbackLogged = true
                    DiagnosticLogger.log("TOUCH", "nối sớm không được → chuyển nối sau khi đoạn xong")
                }
                schedulePump()
                return
            }
            forceClose("không nối được đoạn kéo")
            return
        }
        stroke = continued
        currentX = toX
        currentY = toY
        chunks++
        lastDispatchAt = SystemClock.uptimeMillis()
        dispatch(continued) { ok ->
            if (!ok) {
                forceClose("đoạn kéo bị huỷ")
            } else if (!dispatchAhead) {
                // Chế độ nối-sau: đoạn vừa xong thì đẩy đoạn kế ngay.
                schedulePump()
            }
        }
        if (dispatchAhead) schedulePump()
    }

    private fun finish() {
        main.removeCallbacks(pumpRunnable)
        main.removeCallbacks(watchdog)
        if (!down) {
            if (lastActive === this) lastActive = null
            return
        }
        val previous = stroke
        down = false
        pendingRelease = false
        stroke = null
        if (lastActive === this) lastActive = null
        if (previous == null) return
        val path = Path().apply {
            moveTo(currentX, currentY)
            lineTo(targetX, targetY)
        }
        val closing = runCatching { previous.continueStroke(path, 0L, FINAL_MS, false) }.getOrNull()
        val held = SystemClock.uptimeMillis() - startedAt
        if (closing == null) {
            DiagnosticLogger.log("TOUCH", "không đóng được cú chạm", "đã nhả trạng thái nội bộ")
            return
        }
        dispatch(closing) { }
        DiagnosticLogger.log(
            "TOUCH",
            "nhả chạm",
            "giữ $held ms · $chunks đoạn · đi ${movedPx.toInt()} px"
        )
    }

    private fun forceClose(reason: String) {
        if (!down) return
        main.removeCallbacks(pumpRunnable)
        main.removeCallbacks(watchdog)
        val previous = stroke
        down = false
        pendingRelease = false
        stroke = null
        if (lastActive === this) lastActive = null
        if (previous == null) return
        val path = Path().apply {
            moveTo(currentX, currentY)
            lineTo(targetX, targetY)
        }
        val closing = runCatching { previous.continueStroke(path, 0L, FINAL_MS, false) }.getOrNull()
        if (closing == null) {
            DiagnosticLogger.log(
                "TOUCH",
                "KHÔNG ĐÓNG ĐƯỢC stroke",
                "hệ thống đã huỷ gesture trước đó ($reason) — đã xoá trạng thái nội bộ"
            )
            return
        }
        dispatch(closing) { }
        DiagnosticLogger.log("TOUCH", "buộc nhả", reason)
    }

    private fun dispatch(
        strokeDescription: GestureDescription.StrokeDescription,
        onResult: (Boolean) -> Unit
    ) {
        val gesture = GestureDescription.Builder().addStroke(strokeDescription).build()
        val accepted = runCatching {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(description: GestureDescription?) = onResult(true)

                    override fun onCancelled(description: GestureDescription?) {
                        DiagnosticLogger.log("TOUCH", "hệ thống huỷ cử chỉ chạm")
                        onResult(false)
                    }
                },
                main
            )
        }.getOrDefault(false)
        if (!accepted) {
            DiagnosticLogger.log("TOUCH", "dispatchGesture từ chối")
            onResult(false)
        }
    }

    companion object {
        /** Độ dài mỗi đoạn. Dài hơn chút để ít điểm nối, cú kéo trông liền hơn. */
        private const val CHUNK_MS = DragTimeline.CHUNK_MS

        /** Gửi đoạn kế sớm chừng này trước khi đoạn hiện tại hết hạn. */
        private const val LEAD_MS = DragTimeline.LEAD_MS

        private const val FINAL_MS = DragTimeline.FINAL_MS
        private const val WATCHDOG_MS = 120L

        @Volatile
        var lastActive: TouchDragController? = null
            private set

        fun releaseAny() {
            val active = lastActive
            if (active == null) {
                DiagnosticLogger.log("TOUCH", "không có lần chạm nào đang giữ")
                return
            }
            active.abort("nhả khẩn cấp") {
                DiagnosticLogger.log("TOUCH", "đã gửi lệnh nhả khẩn cấp")
            }
        }

        fun isHolding(): Boolean = lastActive?.isDown == true
    }
}
