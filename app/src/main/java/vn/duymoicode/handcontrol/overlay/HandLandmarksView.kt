package vn.duymoicode.handcontrol.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

/**
 * Vẽ khung xương bàn tay lên trên khung hình camera để **nhìn tận mắt** model có thấy tay không.
 *
 * Vẽ đối xứng gương theo trục ngang để khớp với preview đã lật (người dùng thấy như soi gương).
 * Điểm đỏ = đầu ngón cái, điểm cyan = đầu ngón trỏ, đường nối giữa hai điểm = trạng thái chạm ngón.
 */
@SuppressLint("ViewConstructor")
class HandLandmarksView(context: Context) : View(context) {

    private val bone = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = Color.parseColor("#B34DE1FF")
    }
    private val joint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EAF9FF")
    }
    private val thumbTip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6B6B")
    }
    private val indexTip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4DE1FF")
    }
    private val middleTip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD24D")
    }
    private val pinkyTip = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF8FC7")
    }
    private val pinchLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = Color.parseColor("#FFC46B")
    }
    /** Nét đứt nối 3 đầu ngón về điểm con trỏ. */
    private val centerLink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = Color.parseColor("#7FFFFFFF")
        pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(6f), dp(5f)), 0f)
    }
    /** Quầng quanh điểm con trỏ. */
    private val centerGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.5f)
        color = Color.parseColor("#994DE1FF")
    }
    private val centerDot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EAF9FF")
    }
    private val centerCross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = Color.parseColor("#CC4DE1FF")
    }

    private var points: FloatArray? = null
    private var pinchRatio: Float = 1f
    private var transform = vn.duymoicode.handcontrol.interaction.PreviewTransform(
        previewMirror = false,
        skeletonMirror = false,
        rotate180 = false
    )
    private var imageWidth = 0
    private var imageHeight = 0

    /** Cùng cờ với preview để khung xương và hình không bao giờ lệch nhau. */
    fun setTransform(value: vn.duymoicode.handcontrol.interaction.PreviewTransform) {
        transform = value
        invalidate()
    }

    /** Cỡ ảnh đã đưa vào model — cần để chiếu đúng kiểu FILL_CENTER (cắt hai bên). */
    fun setFrameSize(width: Int, height: Int) {
        if (imageWidth == width && imageHeight == height) return
        imageWidth = width
        imageHeight = height
        invalidate()
    }

    fun update(points: FloatArray?, pinchRatio: Float) {
        this.points = points
        this.pinchRatio = pinchRatio
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val pts = points ?: return
        if (pts.size < 42) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Chiếu giống hệt cách PreviewView hiển thị: phóng đều rồi cắt giữa (FILL_CENTER).
        // Dùng chung ViewMapper với app trước — đó là phần đã được kiểm chứng khớp trên máy này.
        val layout = if (imageWidth > 0 && imageHeight > 0) {
            vn.duymoicode.handcontrol.render.ViewMapper.layout(imageWidth, imageHeight, w, h)
        } else {
            null
        }

        fun mapped(index: Int): Pair<Float, Float> {
            val (nx, ny) = transform.mapLandmark(pts[index * 2], pts[index * 2 + 1])
            return if (layout == null) {
                nx * w to ny * h
            } else {
                vn.duymoicode.handcontrol.render.ViewMapper.viewX(layout, nx, false) to
                    vn.duymoicode.handcontrol.render.ViewMapper.viewY(layout, ny, false)
            }
        }

        fun px(index: Int): Float = mapped(index).first
        fun py(index: Int): Float = mapped(index).second

        for (bone in BONES) {
            canvas.drawLine(px(bone[0]), py(bone[0]), px(bone[1]), py(bone[1]), this.bone)
        }
        for (i in 0 until 21) {
            val paint = when (i) {
                4 -> thumbTip
                8 -> indexTip
                12 -> middleTip
                20 -> pinkyTip
                else -> joint
            }
            canvas.drawCircle(px(i), py(i), if (i == 4 || i == 8 || i == 12 || i == 20) dp(5f) else dp(2.6f), paint)
        }
        // Điểm con trỏ thật của app = trung điểm đầu ngón cái (4), ngón giữa (12), ngón út (20).
        // Vẽ đúng điểm đó trong test cam để mắt thấy con trỏ sẽ nằm ở đâu.
        val cx = (px(4) + px(12) + px(20)) / 3f
        val cy = (py(4) + py(12) + py(20)) / 3f
        canvas.drawLine(px(4), py(4), cx, cy, centerLink)
        canvas.drawLine(px(12), py(12), cx, cy, centerLink)
        canvas.drawLine(px(20), py(20), cx, cy, centerLink)
        canvas.drawCircle(cx, cy, dp(9f), centerGlow)
        canvas.drawCircle(cx, cy, dp(4.5f), centerDot)
        canvas.drawLine(cx - dp(13f), cy, cx + dp(13f), cy, centerCross)
        canvas.drawLine(cx, cy - dp(13f), cx, cy + dp(13f), centerCross)

        canvas.drawLine(px(4), py(4), px(8), py(8), pinchLine)
        // Vòng quanh đầu ngón trỏ: đổi màu khi đang chạm ngón
        pinchLine.color = if (pinchRatio <= 0.45f) Color.parseColor("#6BE59A") else Color.parseColor("#FFC46B")
        canvas.drawCircle(px(8), py(8), dp(13f), pinchLine)
    }

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private companion object {
        /** Các cặp khớp nối với nhau (rút gọn: lòng bàn tay + 4 ngón + ngón cái). */
        val BONES = arrayOf(
            intArrayOf(0, 1), intArrayOf(1, 2), intArrayOf(2, 3), intArrayOf(3, 4),
            intArrayOf(0, 5), intArrayOf(5, 6), intArrayOf(6, 7), intArrayOf(7, 8),
            intArrayOf(5, 9), intArrayOf(9, 10), intArrayOf(10, 11), intArrayOf(11, 12),
            intArrayOf(9, 13), intArrayOf(13, 14), intArrayOf(14, 15), intArrayOf(15, 16),
            intArrayOf(13, 17), intArrayOf(17, 18), intArrayOf(18, 19), intArrayOf(19, 20),
            intArrayOf(0, 17)
        )
    }
}
