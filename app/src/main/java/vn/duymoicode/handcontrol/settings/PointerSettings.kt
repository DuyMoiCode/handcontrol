package vn.duymoicode.handcontrol.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Cấu hình con trỏ, lưu trong máy và chia sẻ qua [StateFlow] để service đọc ngay khi người dùng đổi.
 *
 * - [gain]: độ nhạy. 1× = vùng hoạt động 75 % giữa khung; 2× = phải di tay một nửa quãng đường
 *   để đi hết màn hình (nhạy gấp đôi). Cho phép 0,5×–2×.
 * - [mirrorPreview] / [mirrorSkeleton] / [rotate180]: sửa hướng khung hình test cam. Mặc định
 *   gương + lật xương BẬT vì phần lớn ROM (Xiaomi/HyperOS) trả luồng phân tích ngược.
 */
data class PointerConfig(
    val gain: Float = 1f,
    val mirrorPreview: Boolean = true,
    /** Lật khung xương độc lập với hình — để khớp đúng trên từng ROM. */
    val mirrorSkeleton: Boolean = true,
    val rotate180: Boolean = false,
    val touchEnabled: Boolean = true,
    /** Tỉ lệ vào "chạm": khoảng cách(4↔8) / bề rộng lòng bàn tay. Nhỏ hơn = phải chạm sát hơn. */
    val pinchEnter: Float = 0.30f,
    /** Hệ số kéo: 1 = 1:1, 1,6 = nội dung đi 1,6 lần quãng tay (cuộn nhanh hơn). */
    val dragGain: Float = 1.6f
)

object PointerSettings {

    private const val PREFS = "handcontrol.pointer"
    private const val KEY_GAIN = "gain"
    private const val KEY_MIRROR = "mirror"
    private const val KEY_MIRROR_SKELETON = "mirrorSkeleton"
    private const val KEY_ROTATE = "rotate180"
    private const val KEY_TOUCH = "touch"
    private const val KEY_VERSION = "version"
    private const val KEY_PINCH = "pinchEnter"
    private const val KEY_DRAG_GAIN = "dragGain"

    private var appContext: Context? = null

    private val _config = MutableStateFlow(PointerConfig())
    val config: StateFlow<PointerConfig> = _config

    fun init(context: Context) {
        if (appContext != null) return
        val ctx = context.applicationContext
        appContext = ctx
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Bản 16 (build 51) đổi mặc định hướng khung hình: gương + lật xương BẬT, quay 180° TẮT
        // vì phần lớn ROM (Xiaomi/HyperOS) trả luồng phân tích ngược → đặt lại một lần.
        if (prefs.getInt(KEY_VERSION, 0) < 4) {
            prefs.edit()
                .putBoolean(KEY_MIRROR, true)
                .putBoolean(KEY_MIRROR_SKELETON, true)
                .putBoolean(KEY_ROTATE, false)
                .putInt(KEY_VERSION, 4)
                .apply()
        }
        _config.value = PointerConfig(
            gain = prefs.getFloat(KEY_GAIN, 1f).coerceIn(MIN_GAIN, MAX_GAIN),
            mirrorPreview = prefs.getBoolean(KEY_MIRROR, true),
            mirrorSkeleton = prefs.getBoolean(KEY_MIRROR_SKELETON, true),
            rotate180 = prefs.getBoolean(KEY_ROTATE, false),
            touchEnabled = prefs.getBoolean(KEY_TOUCH, true),
            pinchEnter = prefs.getFloat(KEY_PINCH, 0.30f).coerceIn(MIN_PINCH, MAX_PINCH),
            dragGain = prefs.getFloat(KEY_DRAG_GAIN, 1.6f).coerceIn(MIN_DRAG_GAIN, MAX_DRAG_GAIN)
        )
    }

    fun setGain(value: Float) = update { it.copy(gain = value.coerceIn(MIN_GAIN, MAX_GAIN)) }

    fun toggleMirror() = update { it.copy(mirrorPreview = !it.mirrorPreview) }

    fun toggleSkeletonMirror() = update { it.copy(mirrorSkeleton = !it.mirrorSkeleton) }

    fun toggleRotate() = update { it.copy(rotate180 = !it.rotate180) }

    fun setTouchEnabled(enabled: Boolean) = update { it.copy(touchEnabled = enabled) }

    /** Chế độ chờ cảm biến tiệm cận có đang bật không (để service khởi động lại đúng trạng thái). */
    fun isStandbyOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("standbyOn", false)

    fun setStandbyOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()?.putBoolean("standbyOn", on)?.apply()
    }

    /**
     * Con trỏ bật **thủ công** (không qua chế độ chờ) có đang bật không.
     * Tách khỏi [isStandbyOn] vì hai chế độ loại trừ nhau nhưng phải nhớ riêng:
     * - chờ: sống qua kill, camera tắt
     * - thủ công: chỉ sống khi app còn, kill app là tắt
     */
    fun isPointerOn(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("pointerOn", false)

    fun setPointerOn(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()?.putBoolean("pointerOn", on)?.apply()
    }

    fun setDragGain(value: Float) =
        update { it.copy(dragGain = value.coerceIn(MIN_DRAG_GAIN, MAX_DRAG_GAIN)) }

    fun setPinchEnter(value: Float) =
        update { it.copy(pinchEnter = value.coerceIn(MIN_PINCH, MAX_PINCH)) }

    private fun update(block: (PointerConfig) -> PointerConfig) {
        val next = block(_config.value)
        _config.value = next
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_GAIN, next.gain)
            .putBoolean(KEY_MIRROR, next.mirrorPreview)
            .putBoolean(KEY_MIRROR_SKELETON, next.mirrorSkeleton)
            .putBoolean(KEY_ROTATE, next.rotate180)
            .putBoolean(KEY_TOUCH, next.touchEnabled)
            .putFloat(KEY_PINCH, next.pinchEnter)
            .putFloat(KEY_DRAG_GAIN, next.dragGain)
            .apply()
    }

    const val MIN_DRAG_GAIN = 0.8f
    const val MAX_DRAG_GAIN = 3f
    const val DRAG_GAIN_STEP = 0.2f

    const val MIN_PINCH = 0.12f
    const val MAX_PINCH = 0.60f
    const val PINCH_STEP = 0.02f

    /** Ngưỡng nhả = ngưỡng vào × hệ số này (trễ, chống nhấp nháy). */
    const val PINCH_RELEASE_FACTOR = 1.55f

    const val MIN_GAIN = 0.5f
    const val MAX_GAIN = 2f
    const val STEP = 0.25f

    /**
     * Chế độ chờ **luôn chạy nền**: bật chờ là service sống qua kill + giữ thông báo thường trực.
     * Hai khái niệm cũ (chờ / chạy nền) đã gộp làm một để không có hai công tắc chồng nhau.
     */
    fun isBackgroundEnabled(context: android.content.Context): Boolean = isStandbyOn(context)

    fun setBackgroundEnabled(context: android.content.Context, value: Boolean) =
        setStandbyOn(context, value)

}
