package vn.duymoicode.handcontrol.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Trạng thái cảm biến tiệm cận tại một thời điểm. */
data class ProximitySnapshot(
    val available: Boolean = false,
    val name: String = "—",
    val vendor: String = "—",
    val maxRangeCm: Float = 0f,
    val resolutionCm: Float = 0f,
    val powerMa: Float = 0f,
    /** null = chưa có sự kiện nào. */
    val distanceCm: Float? = null,
    val near: Boolean = false,
    /** true nếu cảm biến chỉ trả về near/far (maxRange rất nhỏ, ví dụ 5 cm). */
    val binary: Boolean = false,
    val eventsTotal: Int = 0,
    val eventsWhileBackground: Int = 0,
    val eventsWhileScreenOff: Int = 0,
    val lastEventAtMs: Long = 0L,
    val lastEventNote: String = "",
    val monitoring: Boolean = false
)

/** Trạng thái camera của foreground service. */
data class CameraSnapshot(
    val running: Boolean = false,
    val frames: Long = 0L,
    val fps: Float = 0f,
    val lastFrameAtMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val rotationDegrees: Int = 0,
    val lens: String = "—",
    val error: String? = null,
    val backgroundFrames: Long = 0L,
    val frameStallMs: Long = 0L
)

/** Trạng thái kết nối của dịch vụ trợ năng. */
data class A11ySnapshot(
    val connected: Boolean = false,
    val screenWidth: Int = 0,
    val screenHeight: Int = 0,
    val lastGlobalAction: String = "",
    val note: String = ""
)

/** Trạng thái con trỏ tay. */
data class PointerSnapshot(
    val active: Boolean = false,
    val handSeen: Boolean = false,
    val fps: Float = 0f,
    val pinch: String = "IDLE",
    val pinchRatio: Float = 0f,
    val taps: Int = 0,
    val x: Float = 0f,
    val y: Float = 0f,
    val error: String? = null
)

/** Trạng thái service. */
data class ServiceSnapshot(
    val state: String = "DISABLED",
    val sinceMs: Long = 0L,
    val note: String = ""
)

/**
 * Kênh trạng thái dùng chung giữa service (luồng camera/cảm biến) và Compose.
 *
 * Mọi thứ đi qua `StateFlow` để UI chỉ recompose phần thay đổi — không có callback nào chạm vào
 * Compose trong lúc camera chạy.
 */
object Phase0State {

    val proximity = MutableStateFlow(ProximitySnapshot())
    val camera = MutableStateFlow(CameraSnapshot())
    val service = MutableStateFlow(ServiceSnapshot())
    val a11y = MutableStateFlow(A11ySnapshot())
    val pointer = MutableStateFlow(PointerSnapshot())

    /** Service con trỏ/chờ có đang chạy thật không (KHÔNG dùng chung với [service] của Phase 0). */
    val pointerRunning = MutableStateFlow(false)

    /** Trạng thái chế độ chờ bằng cảm biến tiệm cận. */
    val gate = MutableStateFlow("tắt")

    /** Activity đang hiển thị (dùng để gắn nhãn "sự kiện khi ở nền"). */
    @Volatile
    var appForeground: Boolean = false

    fun updateProximity(block: (ProximitySnapshot) -> ProximitySnapshot) {
        proximity.value = block(proximity.value)
    }

    fun updateCamera(block: (CameraSnapshot) -> CameraSnapshot) {
        camera.value = block(camera.value)
    }

    fun updateService(block: (ServiceSnapshot) -> ServiceSnapshot) {
        service.value = block(service.value)
    }

    fun resetCamera() {
        camera.value = CameraSnapshot()
    }
}
