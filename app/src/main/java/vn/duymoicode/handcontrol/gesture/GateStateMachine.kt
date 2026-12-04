package vn.duymoicode.handcontrol.gesture

/**
 * Máy trạng thái của **chế độ chờ cảm biến tiệm cận** — tách khỏi Android để test được mọi ngoại lệ.
 *
 * Trạng thái:
 *  - [GateState.OFF]      : chưa bật chế độ chờ.
 *  - [GateState.STANDBY]  : đang chờ cảm biến, **camera tắt**.
 *  - [GateState.CHECKING] : vừa có vật ở gần, camera mở, đang trong cửa sổ 5 giây kiểm tra tay xoè.
 *  - [GateState.ACTIVE]   : đã thấy tay xoè → con trỏ đang chạy.
 *
 * Lỗi từng gặp trên máy thật: sau lần kích hoạt đầu tiên, cờ "camera đang mở" không được hạ nên
 * cảm biến kích hoạt lần sau đều bị bỏ qua. Vì vậy mọi chuyển trạng thái ở đây đều **trả về hành
 * động cần làm** (mở/đóng camera, hiện/ẩn lớp phủ) để service chỉ việc thực thi, không tự quyết
 * dựa trên cờ rời rạc.
 */
enum class GateState { OFF, STANDBY, CHECKING, ACTIVE }

enum class GateAction {
    OPEN_CAMERA,
    CLOSE_CAMERA,
    SHOW_OVERLAY,
    REMOVE_OVERLAY,
    ACTIVATED,
    BACK_TO_WAITING
}

class GateStateMachine(
    private val checkWindowMs: Long = 5_000L,
    private val lostTimeoutMs: Long = 5_000L,
    private val confirmFrames: Int = 2,
    private val nearDebounceMs: Long = 1_200L
) {

    var state: GateState = GateState.OFF
        private set

    private var openStreak = 0
    private var checkStartedAt = 0L
    private var lastNearAt: Long? = null
    private var lostAt = 0L
    var lastHandAtMs = 0L
        private set

    /** Bật chế độ chờ. */
    fun start(): List<GateAction> {
        state = GateState.STANDBY
        openStreak = 0
        lostAt = 0L
        return emptyList()
    }

    /** Tắt hẳn (người dùng bấm tắt hoặc service dừng). */
    fun stop(): List<GateAction> {
        val wasCamera = state == GateState.CHECKING || state == GateState.ACTIVE
        state = GateState.OFF
        openStreak = 0
        lostAt = 0L
        return if (wasCamera) listOf(GateAction.CLOSE_CAMERA, GateAction.REMOVE_OVERLAY) else emptyList()
    }

    /**
     * Tạm ngưng chế độ chờ khi người dùng **bật con trỏ bằng nút**: trong lúc điều khiển thủ công
     * thì không dùng cảm biến nữa. Không trả hành động nào (camera do chế độ thủ công quản lý).
     */
    fun suspend() {
        state = GateState.OFF
        openStreak = 0
        lostAt = 0L
        lastNearAt = null
    }

    /** Cảm biến báo có vật ở gần. */
    fun proximityNear(now: Long): List<GateAction> {
        if (state != GateState.STANDBY) return emptyList()
        val prev = lastNearAt
        if (prev != null && now - prev < nearDebounceMs) return emptyList()
        lastNearAt = now
        state = GateState.CHECKING
        openStreak = 0
        checkStartedAt = now
        return listOf(GateAction.OPEN_CAMERA, GateAction.SHOW_OVERLAY)
    }

    /** Cảm biến báo đã rời ra — chỉ cần để lần sau kích hoạt lại được. */
    fun proximityFar() {
        openStreak = 0
        // Rời ra rồi thì lần GẦN kế tiếp phải ăn NGAY (trước đây bị debounce nuốt mất
        // nên người dùng phải đưa tay vào cảm biến 1–2 lần mới kích hoạt lại được).
        lastNearAt = null
    }

    /** Một khung hình có/không thấy tay xoè. */
    fun frame(open: Boolean, now: Long): List<GateAction> {
        return when (state) {
            GateState.CHECKING -> {
                openStreak = if (open) openStreak + 1 else 0
                if (openStreak >= confirmFrames) {
                    state = GateState.ACTIVE
                    lastHandAtMs = now
                    lostAt = 0L
                    listOf(GateAction.ACTIVATED)
                } else {
                    emptyList()
                }
            }
            GateState.ACTIVE -> {
                lastHandAtMs = now
                lostAt = 0L
                emptyList()
            }
            else -> emptyList()
        }
    }

    /**
     * Có khung hình mới (tay vẫn ở trước camera) → **xoá mốc mất tay**.
     * Thiếu bước này bộ đếm 5 giây sẽ cộng dồn qua nhiều lần mất tay (bỏ tay 4 s, cho tay vào,
     * bỏ tay 2 s là bị tắt oan).
     */
    fun handSeen(now: Long) {
        if (state != GateState.ACTIVE) return
        lastHandAtMs = now
        lostAt = 0L
    }

    /**
     * Gọi khi quá lâu không có khung hình nào (mất tay). Trả về hành động đóng camera khi đã quá hạn.
     */
    fun handLost(now: Long): List<GateAction> {
        if (state != GateState.ACTIVE) return emptyList()
        if (lostAt == 0L) {
            lostAt = now
            return emptyList()
        }
        if (now - lostAt < lostTimeoutMs) return emptyList()
        state = GateState.STANDBY
        openStreak = 0
        lostAt = 0L
        return listOf(GateAction.CLOSE_CAMERA, GateAction.REMOVE_OVERLAY, GateAction.BACK_TO_WAITING)
    }

    /** Gọi theo nhịp (1 giây) để xử lý hết hạn cửa sổ kiểm tra. */
    fun tick(now: Long): List<GateAction> {
        if (state != GateState.CHECKING) return emptyList()
        if (now - checkStartedAt < checkWindowMs) return emptyList()
        state = GateState.STANDBY
        openStreak = 0
        checkStartedAt = 0L
        return listOf(GateAction.CLOSE_CAMERA, GateAction.REMOVE_OVERLAY, GateAction.BACK_TO_WAITING)
    }

    /** Khung còn lại của cửa sổ kiểm tra (ms); 0 nếu không ở trạng thái kiểm tra. */
    fun checkRemainingMs(now: Long): Long =
        if (state == GateState.CHECKING) (checkWindowMs - (now - checkStartedAt)).coerceAtLeast(0L) else 0L
}
