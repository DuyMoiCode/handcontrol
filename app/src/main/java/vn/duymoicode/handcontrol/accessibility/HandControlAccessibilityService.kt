package vn.duymoicode.handcontrol.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import vn.duymoicode.handcontrol.data.A11ySnapshot
import vn.duymoicode.handcontrol.data.Phase0State
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger

/**
 * Dịch vụ trợ năng **chỉ để bơm cử chỉ** (`canPerformGestures="true"`).
 *
 * Không đọc nội dung màn hình (`canRetrieveWindowContent="false"`), không đọc chữ người dùng gõ.
 * Người dùng phải tự bật trong Cài đặt → Trợ năng; ứng dụng không thể và không cố tự bật.
 *
 * Ngoài `dispatchGesture`, lớp này còn mở **thang chẩn đoán** để biết hỏng ở tầng nào:
 * `performGlobalAction()` (Back/Home/Gần đây) không cần bơm cử chỉ — nếu nó chạy thì dịch vụ đã
 * kết nối thật, còn nếu bơm cử chỉ không ăn thì lỗi nằm ở tầng injection của ROM.
 */
class HandControlAccessibilityService : AccessibilityService() {

    val injector: GestureInjector by lazy { GestureInjector(this) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        publishSnapshot()
        DiagnosticLogger.log(
            "A11Y",
            "dịch vụ trợ năng đã kết nối",
            "màn hình ${Phase0State.a11y.value.screenWidth}×${Phase0State.a11y.value.screenHeight}"
        )
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        DiagnosticLogger.log("A11Y", "dịch vụ trợ năng bị ngắt")
        instance = null
        Phase0State.a11y.value = A11ySnapshot(connected = false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        Phase0State.a11y.value = A11ySnapshot(connected = false)
        DiagnosticLogger.log("A11Y", "dịch vụ trợ năng bị huỷ")
        super.onDestroy()
    }

    override fun onInterrupt() {
        DiagnosticLogger.log("A11Y", "hệ thống yêu cầu ngắt cử chỉ đang chạy")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Không dùng nội dung sự kiện. Chỉ ghi lại khi đổi ứng dụng để biết cử chỉ sẽ đi đâu.
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString() ?: return
            if (pkg != packageName) DiagnosticLogger.log("A11Y", "ứng dụng đang hiện", pkg)
        }
    }

    /**
     * Tầng 1 của thang chẩn đoán: hành động toàn cục **không** dùng bơm cử chỉ.
     * Nếu Back/Home chạy được thì dịch vụ đã kết nối và có hiệu lực.
     */
    fun runGlobalAction(action: Int, label: String): Boolean {
        val ok = runCatching { performGlobalAction(action) }.getOrDefault(false)
        Phase0State.a11y.value = Phase0State.a11y.value.copy(lastGlobalAction = label)
        DiagnosticLogger.log(
            "A11Y",
            "hành động toàn cục: $label",
            if (ok) "đã gửi" else "THẤT BẠI (dịch vụ không có hiệu lực)"
        )
        return ok
    }

    private fun publishSnapshot() {
        val (width, height) = screenSizePx()
        Phase0State.a11y.value = A11ySnapshot(
            connected = true,
            screenWidth = width,
            screenHeight = height,
            note = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "API ${Build.VERSION.SDK_INT}" else "API ${Build.VERSION.SDK_INT}"
        )
    }

    private fun screenSizePx(): Pair<Int, Int> {
        val manager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds: Rect = manager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            manager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    companion object {

        @Volatile
        var instance: HandControlAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            val target = ComponentName(context, HandControlAccessibilityService::class.java)
            return manager.getEnabledAccessibilityServiceList(FEEDBACK_ALL)
                .any { info ->
                    val service = info.resolveInfo?.serviceInfo ?: return@any false
                    ComponentName(service.packageName, service.name) == target
                }
        }
    }
}

/** `AccessibilityServiceInfo.FEEDBACK_ALL_MASK`. */
private const val FEEDBACK_ALL = 0xFFFFFFFF.toInt()
