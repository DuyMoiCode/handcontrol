package vn.duymoicode.handcontrol.interaction

/**
 * Đổi toạ độ bàn tay (chuẩn hoá 0..1 trong **ảnh camera**) sang toạ độ **màn hình**.
 *
 * Ba bước, tách riêng để test được:
 * 1. [upright] — xoay ảnh về đúng chiều người dùng đang nhìn (0/90/180/270).
 * 2. [mirrorU] — camera trước cho ảnh ngược chiều chuyển động của tay; lật trục ngang để
 *    "tay sang phải → con trỏ sang phải".
 * 3. [toScreen] — co vùng hoạt động (mặc định 70% giữa khung) cho kín màn hình, rồi ép vào biên.
 *
 * Dùng **cùng một** phép cho con trỏ và cho điểm chạm, nên hai thứ không bao giờ lệch nhau.
 */
object PointerMapper {

    /** Xoay toạ độ chuẩn hoá về đúng chiều (góc theo chiều kim đồng hồ). */
    fun upright(x: Float, y: Float, rotationDegrees: Int): Pair<Float, Float> {
        return when (((rotationDegrees % 360) + 360) % 360) {
            90 -> (1f - y) to x
            180 -> (1f - x) to (1f - y)
            270 -> y to (1f - x)
            else -> x to y
        }
    }

    /** Lật gương trục ngang cho camera trước. */
    fun mirrorU(u: Float, mirrored: Boolean): Float = if (mirrored) 1f - u else u

    /**
     * @param region tỉ lệ vùng giữa khung được dùng (0.3–1.0). 0.7 = phải di tay trong 70% giữa
     *   khung mới đi hết màn hình — vừa phải, không quá nhạy.
     * @param margin px chừa mép để con trỏ không dính sát cạnh.
     */
    fun toScreen(
        u: Float,
        v: Float,
        widthPx: Float,
        heightPx: Float,
        region: Float = 0.7f,
        margin: Float = 0f
    ): Pair<Float, Float> {
        val safeRegion = region.coerceIn(0.2f, 1f)
        val start = (1f - safeRegion) / 2f
        val nu = ((u - start) / safeRegion).coerceIn(0f, 1f)
        val nv = ((v - start) / safeRegion).coerceIn(0f, 1f)
        val x = (nu * widthPx).coerceIn(margin, (widthPx - margin).coerceAtLeast(margin))
        val y = (nv * heightPx).coerceIn(margin, (heightPx - margin).coerceAtLeast(margin))
        return x to y
    }

    /**
     * Độ nhạy → vùng hoạt động. 1× = 75 % giữa khung; 2× = 37,5 % (đi hết màn hình với nửa quãng
     * đường); 0,5× = cả khung (phải vung tay rộng).
     */
    /**
     * Vùng hoạt động theo độ nhạy.
     *
     * Nhân thêm [EDGE_STRETCH] vì **trung điểm ba đầu ngón** không bao giờ ra tới mép khung hình
     * (bàn tay còn phải nằm trong khung): thực tế chỉ tới ~0,86. Không bù phần thiếu này thì con
     * trỏ dừng cách mép màn hình một quãng — đúng lỗi "không ra được viền".
     */
    fun regionForGain(gain: Float): Float =
        (DEFAULT_REGION * EDGE_STRETCH / gain.coerceIn(MIN_GAIN, MAX_GAIN)).coerceIn(0.2f, 1f)

    /**
     * Khuếch đại chuyển động **quanh điểm bắt đầu nhấn** (không làm điểm chạm đầu tiên bị nhảy).
     *
     * gain = 1 → 1:1; gain = 1,6 → nội dung đi 1,6 lần quãng tay, nên cuộn bằng một quãng tay ngắn
     * vẫn đủ xa. Kết quả được ép trong màn hình.
     */
    fun applyDragGain(
        anchorX: Float,
        anchorY: Float,
        x: Float,
        y: Float,
        gain: Float,
        widthPx: Float,
        heightPx: Float
    ): Pair<Float, Float> {
        val safeGain = gain.coerceIn(0.5f, 3f)
        val outX = (anchorX + (x - anchorX) * safeGain).coerceIn(0f, widthPx)
        val outY = (anchorY + (y - anchorY) * safeGain).coerceIn(0f, heightPx)
        return outX to outY
    }

    /**
     * Chiếu toạ độ chuẩn hoá (0..1 sau khi nén vùng theo độ nhạy) ra **toàn màn hình**.
     *
     * Không dùng phép FILL_CENTER của ảnh 4:3 vào màn hình 20:9 vì như vậy hai bên bị cắt rất
     * nhiều → con trỏ không bao giờ ra tới mép trái/phải ("viền quá dày").
     */
    fun screenFromNormalized(
        u: Float,
        v: Float,
        widthPx: Float,
        heightPx: Float,
        marginPx: Float
    ): Pair<Float, Float> {
        val usableW = (widthPx - marginPx * 2f).coerceAtLeast(1f)
        val usableH = (heightPx - marginPx * 2f).coerceAtLeast(1f)
        val x = marginPx + u.coerceIn(0f, 1f) * usableW
        val y = marginPx + v.coerceIn(0f, 1f) * usableH
        return x to y
    }

    /** Chuỗi đầy đủ: landmark → pixel màn hình. */
    fun landmarkToScreen(
        x: Float,
        y: Float,
        rotationDegrees: Int,
        mirrored: Boolean,
        widthPx: Float,
        heightPx: Float,
        region: Float = 0.7f,
        margin: Float = 0f
    ): Pair<Float, Float> {
        val (ux, uy) = upright(x, y, rotationDegrees)
        return toScreen(mirrorU(ux, mirrored), uy, widthPx, heightPx, region, margin)
    }
    private const val DEFAULT_REGION = 0.75f
    private const val EDGE_STRETCH = 0.85f
    private const val MIN_GAIN = 0.4f
    private const val MAX_GAIN = 4f
}

/**
 * Làm mượt con trỏ: lọc thông thấp **thích nghi theo tốc độ** + vùng chết.
 *
 * - Di chậm (tay hơi run): hệ số nhỏ (alpha thấp) → triệt rung, con trỏ gần như đứng yên.
 * - Di nhanh: hệ số lớn → bám sát tay, không bị trễ.
 *
 * Công thức: alpha = lerp(minAlpha, maxAlpha, tốc độ / speedForMax) — giống tinh thần One-Euro
 * nhưng chỉ một phép, không cấp phát, tính được trên JVM.
 */
class PointerSmoother(
    private val minAlpha: Float = 0.16f,
    private val maxAlpha: Float = 0.55f,
    speedForMaxPxPerSec: Float = 900f,
    deadZonePx: Float = 1.5f
) {
    private var speedForMaxPxPerSec: Float = speedForMaxPxPerSec
    private var deadZonePx: Float = deadZonePx

    /**
     * Cập nhật ngưỡng theo màn hình đang chạy. Ngưỡng phải tính bằng **dp** vì px trên máy 720p và
     * 1440p rất khác nhau: cùng một rung tay 1 mm sẽ ra số px gấp đôi.
     */
    fun configure(deadZonePx: Float, maxSpeedPxPerSec: Float) {
        this.deadZonePx = deadZonePx.coerceAtLeast(0.1f)
        this.speedForMaxPxPerSec = maxSpeedPxPerSec.coerceAtLeast(1f)
    }
    var x: Float = 0f
        private set
    var y: Float = 0f
        private set
    private var hasValue = false
    private var lastAtMs = 0L

    fun update(targetX: Float, targetY: Float, atMs: Long = 0L): Pair<Float, Float> {
        if (!hasValue) {
            hasValue = true
            x = targetX
            y = targetY
            lastAtMs = atMs
            return x to y
        }
        val dx = targetX - x
        val dy = targetY - y
        val distance = kotlin.math.hypot(dx, dy)
        if (distance < deadZonePx) {
            lastAtMs = atMs
            return x to y
        }
        val dt = if (atMs > lastAtMs && lastAtMs > 0L) (atMs - lastAtMs).toFloat() else 16f
        val speed = distance / (dt / 1000f).coerceAtLeast(0.001f)
        val t = (speed / speedForMaxPxPerSec).coerceIn(0f, 1f)
        val alpha = minAlpha + (maxAlpha - minAlpha) * t
        x += dx * alpha
        y += dy * alpha
        lastAtMs = atMs
        return x to y
    }

    fun reset() {
        hasValue = false
        lastAtMs = 0L
    }

    val hasPosition: Boolean get() = hasValue

}
