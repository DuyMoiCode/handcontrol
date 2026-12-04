package vn.duymoicode.handcontrol.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import vn.duymoicode.handcontrol.gesture.PinchState
import kotlin.math.min

/**
 * Con trỏ ảo: một điểm cyan nhỏ có quầng sáng, đổi màu theo trạng thái chạm ngón.
 *
 * Vẽ bằng Canvas thuần, không cấp phát trong `onDraw` (Paint/Shader tạo một lần) nên không ảnh
 * hưởng FPS của camera.
 */
@SuppressLint("ViewConstructor")
class PointerOverlayView(context: Context) : View(context) {

    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7FF3FF")
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = Color.parseColor("#4DE1FF")
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glowRadius = dp(34f)

    var pointerX = 0f
        private set
    var pointerY = 0f
        private set
    var state: PinchState = PinchState.IDLE
        private set

    private var visible = false
    /** 0 = không rõ ngón · 1 trỏ · 2 giữa · 3 áp út · 4 út. */
    private var finger = 0
    private var pressScale = 1f

    init {
        isClickable = false
        isFocusable = false
        setWillNotDraw(false)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val px = sizePx()
        setMeasuredDimension(px, px)
    }

    private var windowPx = 0

    /** Service đặt cỡ ô theo màn hình thật (xem ScreenMetrics.pointerWindowPx). */
    fun setWindowPx(px: Int) {
        if (px <= 0 || px == windowPx) return
        windowPx = px
        requestLayout()
        invalidate()
    }

    /** Cạnh của ô vuông chứa con trỏ (đủ chỗ cho quầng sáng). */
    fun sizePx(): Int = if (windowPx > 0) windowPx else dp(SIZE_DP).toInt()

    /** Dời con trỏ theo toạ độ **trong ô** (ô có thể bị hệ thống kẹp ở mép màn hình). */
    fun moveLocal(x: Float, y: Float, pinch: PinchState, finger: Int = 0) {
        val changed = !visible || kotlin.math.abs(x - pointerX) > 0.5f ||
            kotlin.math.abs(y - pointerY) > 0.5f || pinch != state
        pointerX = x
        pointerY = y
        this.finger = finger
        state = pinch
        visible = true
        if (visibility != VISIBLE) visibility = VISIBLE
        pressScale = if (pinch == PinchState.PRESSED) 1f else 0.72f
        if (changed) invalidate()
    }

    fun hide() {
        if (!visible) return
        visible = false
        visibility = INVISIBLE
        invalidate()
    }

    val isPointerVisible: Boolean get() = visible

    override fun onDraw(canvas: Canvas) {
        if (!visible) return
        // Con trỏ vẽ theo toạ độ **trong ô**: khi ô bị kẹp ở mép màn hình, điểm vẫn ra đúng mép.
        val cx = pointerX
        val cy = pointerY
        val accent = when (finger) {
            1 -> Color.parseColor("#6BE59A")   // ngón trỏ: nhấn (xanh lá)
            2 -> Color.parseColor("#B57BFF")   // ngón giữa: giữ/kéo (tím)
            3 -> Color.parseColor("#FFD54A")   // ngón áp út: trở về (vàng)
            4 -> Color.parseColor("#FF5D5D")   // ngón út: home (đỏ)
            else -> when (state) {
                PinchState.IDLE -> Color.parseColor("#4DE1FF")
                PinchState.CANDIDATE -> Color.parseColor("#9FE8FF")
                PinchState.PRESSED -> Color.parseColor("#6BE59A")
            }
        }
        val outer = glowRadius * if (state == PinchState.PRESSED) 1.35f else 1f
        glowPaint.shader = RadialGradient(
            cx, cy, outer,
            intArrayOf(
                (accent and 0x00FFFFFF) or 0x66000000,
                (accent and 0x00FFFFFF) or 0x22000000,
                0x00000000
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, outer, glowPaint)
        glowPaint.shader = null

        ringPaint.color = accent
        ringPaint.strokeWidth = dp(2f) * (if (state == PinchState.PRESSED) 1.6f else 1f)
        canvas.drawCircle(cx, cy, dp(13f) * pressScale, ringPaint)

        corePaint.color = accent
        canvas.drawCircle(cx, cy, dp(5.5f), corePaint)

        if (state == PinchState.CANDIDATE) {
            ringPaint.color = Color.parseColor("#9FE8FF")
            ringPaint.strokeWidth = dp(1.4f)
            canvas.drawCircle(cx, cy, dp(20f), ringPaint)
        }
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private companion object {
        /** Cạnh ô vuông của lớp phủ (dp) — nhỏ để không thể chặn cảm ứng toàn màn hình. */
        const val SIZE_DP = 130f
    }
}
