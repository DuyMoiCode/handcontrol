package vn.duymoicode.handcontrol.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger

/**
 * Bơm cử chỉ bằng `AccessibilityService.dispatchGesture()`.
 *
 * Phase 0 cần trả lời ba câu hỏi thực nghiệm:
 * 1. Cử chỉ rời (tap / swipe / long press) có được nhận ở ứng dụng khác không, độ trễ bao nhiêu?
 * 2. `continueStroke()` có giữ được **một lần chạm liên tục** (kéo) qua nhiều lần dispatch không?
 * 3. Khi cử chỉ mới chen vào hoặc bị hệ thống huỷ thì callback báo gì?
 *
 * Mọi kết quả được ghi vào [DiagnosticLogger] kèm độ trễ đo bằng `uptimeMillis`.
 */
class GestureInjector(private val service: AccessibilityService) {

    /** Thực hiện hành động hệ thống: GLOBAL_ACTION_BACK / GLOBAL_ACTION_HOME. */
    fun globalAction(action: Int): Boolean =
        runCatching { service.performGlobalAction(action) }.getOrDefault(false)

    /** Kết quả một lần dispatch. */
    data class Outcome(val ok: Boolean, val latencyMs: Long, val note: String)

    private val main = Handler(Looper.getMainLooper())

    private var dragging = false
    private var lastStroke: GestureDescription.StrokeDescription? = null
    private var lastX = 0f
    private var lastY = 0f
    private var sequenceToken = 0

    val isDragging: Boolean get() = dragging

    // ------------------------------------------------------------------ cử chỉ rời

    fun tap(x: Float, y: Float, onDone: (Outcome) -> Unit = {}) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        dispatch(stroke, "tap ($x, $y)", onDone)
    }

    fun swipe(x0: Float, y0: Float, x1: Float, y1: Float, durationMs: Long = 400L, onDone: (Outcome) -> Unit = {}) {
        val path = Path().apply {
            moveTo(x0, y0)
            lineTo(x1, y1)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        dispatch(stroke, "swipe ($x0,$y0)→($x1,$y1) ${durationMs}ms", onDone)
    }

    fun longPress(x: Float, y: Float, durationMs: Long = 700L, onDone: (Outcome) -> Unit = {}) {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        dispatch(stroke, "long press ($x, $y) ${durationMs}ms", onDone)
    }

    // ------------------------------------------------------------------ kéo liên tục

    /**
     * Chạy một chuỗi kéo: mỗi đoạn là một `StrokeDescription` có `willContinue = true`, đoạn sau
     * nối bằng `StrokeDescription.continueStroke(path, startTime, endTime, willContinue)` — chú ý
     * thứ tự tham số của API này là **path trước**, rồi mới tới thời gian.
     *
     * Không dùng `Thread.sleep` — mỗi đoạn được dispatch khi đoạn trước vừa xong (callback), đúng
     * cách hệ thống yêu cầu.
     */
    fun dragSequence(
        points: List<Pair<Float, Float>>,
        chunkMs: Long = 350L,
        onEvent: (String) -> Unit = {},
        onDone: (Outcome) -> Unit = {}
    ) {
        if (points.size < 2) {
            onDone(Outcome(false, 0L, "cần ít nhất 2 điểm"))
            return
        }
        sequenceToken++
        val token = sequenceToken
        dragging = true
        lastStroke = null
        lastX = points.first().first
        lastY = points.first().second

        val first = Path().apply { moveTo(lastX, lastY) }
        val stroke = GestureDescription.StrokeDescription(first, 0L, chunkMs, true)
        val startedAt = SystemClock.uptimeMillis()
        onEvent("bắt đầu chạm tại (${lastX.toInt()}, ${lastY.toInt()})")
        dispatchRaw(stroke, "drag-start") { outcome ->
            if (token != sequenceToken) return@dispatchRaw
            if (!outcome.ok) {
                dragging = false
                onDone(outcome)
                return@dispatchRaw
            }
            lastStroke = stroke
            continueChain(points, 1, chunkMs, token, startedAt, onEvent, onDone)
        }
    }

    private fun continueChain(
        points: List<Pair<Float, Float>>,
        index: Int,
        chunkMs: Long,
        token: Int,
        startedAt: Long,
        onEvent: (String) -> Unit,
        onDone: (Outcome) -> Unit
    ) {
        if (token != sequenceToken) return
        val previous = lastStroke
        if (previous == null) {
            dragging = false
            onDone(Outcome(false, 0L, "mất stroke trước khi nối"))
            return
        }
        val isLast = index >= points.size - 1
        val next = points[index.coerceAtMost(points.size - 1)]
        val path = Path().apply {
            moveTo(lastX, lastY)
            lineTo(next.first, next.second)
        }
        val continued = runCatching {
            previous.continueStroke(path, 0L, chunkMs, !isLast)
        }.getOrElse { error ->
            dragging = false
            onEvent("continueStroke lỗi: ${error.javaClass.simpleName}")
            onDone(Outcome(false, 0L, "continueStroke lỗi: ${error.message ?: ""}"))
            return
        }
        onEvent("nối đoạn $index → (${next.first.toInt()}, ${next.second.toInt()})")
        dispatchRaw(continued, "drag-$index") { outcome ->
            if (token != sequenceToken) return@dispatchRaw
            lastX = next.first
            lastY = next.second
            if (!outcome.ok) {
                dragging = false
                onEvent("đoạn $index bị huỷ → nhả chạm")
                onDone(outcome)
                return@dispatchRaw
            }
            lastStroke = continued
            if (isLast) {
                dragging = false
                val total = SystemClock.uptimeMillis() - startedAt
                onEvent("kết thúc, tổng $total ms")
                onDone(Outcome(true, total, "kéo xong ${points.size - 1} đoạn"))
            } else {
                continueChain(points, index + 1, chunkMs, token, startedAt, onEvent, onDone)
            }
        }
    }

    /** Huỷ chuỗi kéo đang chạy (không dispatch thêm). */
    fun abortDrag() {
        if (!dragging) return
        sequenceToken++
        dragging = false
        lastStroke = null
        DiagnosticLogger.log("GESTURE", "huỷ chuỗi kéo từ phía ứng dụng")
    }

    // ------------------------------------------------------------------ nội bộ

    private fun dispatch(
        stroke: GestureDescription.StrokeDescription,
        label: String,
        onDone: (Outcome) -> Unit
    ) {
        val startedAt = SystemClock.uptimeMillis()
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val accepted = runCatching {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(description: GestureDescription?) {
                        val latency = SystemClock.uptimeMillis() - startedAt
                        val snap = vn.duymoicode.handcontrol.data.Phase0State.a11y.value
                        DiagnosticLogger.log(
                            "GESTURE",
                            "$label · hoàn tất",
                            "trễ ${latency} ms · màn ${snap.screenWidth}×${snap.screenHeight}"
                        )
                        onDone(Outcome(true, latency, "hoàn tất"))
                    }

                    override fun onCancelled(description: GestureDescription?) {
                        val latency = SystemClock.uptimeMillis() - startedAt
                        DiagnosticLogger.log(
                            "GESTURE",
                            "$label · BỊ HUỶ",
                            "sau ${latency} ms (người dùng chạm màn hình, màn tắt, hoặc ROM chặn)"
                        )
                        onDone(Outcome(false, latency, "bị huỷ"))
                    }
                },
                main
            )
        }.getOrElse { error ->
            DiagnosticLogger.log("GESTURE", "$label · lỗi dispatch", error.message ?: "")
            onDone(Outcome(false, 0L, "lỗi: ${error.message ?: ""}"))
            return
        }
        if (!accepted) {
            DiagnosticLogger.log("GESTURE", "$label · dispatchGesture trả về false")
            onDone(Outcome(false, 0L, "hệ thống từ chối"))
        }
    }

    /** Như [dispatch] nhưng không ghi log hoàn tất (chuỗi kéo tự ghi từng đoạn). */
    private fun dispatchRaw(
        stroke: GestureDescription.StrokeDescription,
        label: String,
        onDone: (Outcome) -> Unit
    ) {
        val startedAt = SystemClock.uptimeMillis()
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        val accepted = runCatching {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(description: GestureDescription?) {
                        onDone(Outcome(true, SystemClock.uptimeMillis() - startedAt, "ok"))
                    }

                    override fun onCancelled(description: GestureDescription?) {
                        DiagnosticLogger.log(
                            "GESTURE",
                            "$label · BỊ HUỶ",
                            "sau ${SystemClock.uptimeMillis() - startedAt} ms"
                        )
                        onDone(Outcome(false, SystemClock.uptimeMillis() - startedAt, "bị huỷ"))
                    }
                },
                main
            )
        }.getOrElse { error ->
            DiagnosticLogger.log("GESTURE", "$label · lỗi", error.message ?: "")
            onDone(Outcome(false, 0L, error.message ?: "lỗi"))
            return
        }
        if (!accepted) {
            DiagnosticLogger.log("GESTURE", "$label · dispatchGesture trả về false")
            onDone(Outcome(false, 0L, "hệ thống từ chối"))
        }
    }
}
