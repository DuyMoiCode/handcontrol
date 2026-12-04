package vn.duymoicode.handcontrol.sensor

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.PowerManager
import vn.duymoicode.handcontrol.data.Phase0State
import vn.duymoicode.handcontrol.data.ProximitySnapshot
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.gesture.ProximityLatch

/**
 * Đọc cảm biến tiệm cận và **đếm cả sự kiện khi ứng dụng ở nền / màn hình tắt** — đây chính là
 * dữ liệu Phase 0 cần để biết cảm biến có dùng được làm tín hiệu kích hoạt hay không.
 *
 * Cùng một lớp dùng cho cả Activity (xem trực tiếp) và foreground service (ghi khi ở nền).
 */
class ProximityMonitor(
    context: Context,
    private val source: String
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val sensorManager =
        appContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val power = appContext.getSystemService(Context.POWER_SERVICE) as PowerManager
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private val latch = ProximityLatch()

    private var total = 0
    private var whileBackground = 0
    private var whileScreenOff = 0
    private var lastAt = 0L
    private var lastNote = ""

    private var started = false

    /** Thông tin tĩnh của cảm biến (kể cả khi chưa bật đo). */
    fun describe(): ProximitySnapshot {
        val current = Phase0State.proximity.value
        val s = sensor
        return if (s == null) {
            current.copy(
                available = false,
                name = "không có cảm biến tiệm cận",
                monitoring = started
            )
        } else {
            current.copy(
                available = true,
                name = s.name,
                vendor = s.vendor,
                maxRangeCm = s.maximumRange,
                resolutionCm = s.resolution,
                powerMa = s.power,
                binary = ProximityLatch.isBinary(s.maximumRange),
                monitoring = started
            )
        }
    }

    fun start() {
        if (started) return
        val s = sensor
        if (s == null) {
            DiagnosticLogger.log("PROX", "[$source] không có cảm biến tiệm cận")
            Phase0State.proximity.value = describe()
            return
        }
        started = true
        sensorManager.registerListener(this, s, SensorManager.SENSOR_DELAY_FASTEST)
        Phase0State.proximity.value = describe()
        DiagnosticLogger.log(
            "PROX",
            "[$source] bắt đầu đo · ${s.name}",
            "max=${s.maximumRange} cm · res=${s.resolution} cm" +
                if (ProximityLatch.isBinary(s.maximumRange)) " · nhị phân (chỉ gần/xa)" else ""
        )
    }

    fun stop() {
        if (!started) return
        started = false
        sensorManager.unregisterListener(this)
        Phase0State.proximity.value = describe()
        DiagnosticLogger.log("PROX", "[$source] dừng đo")
    }

    /** Gọi từ service khi màn hình tắt/bật, để nhãn sự kiện chính xác. */
    fun noteScreenInteractive(interactive: Boolean) {
        lastNote = if (interactive) "màn hình bật" else "màn hình tắt"
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_PROXIMITY) return
        val distance = event.values.firstOrNull() ?: return
        val maxRange = event.sensor.maximumRange
        val changed = latch.update(distance, maxRange)

        total++
        val screenOff = !power.isInteractive
        val background = !Phase0State.appForeground
        if (background) whileBackground++
        if (screenOff) whileScreenOff++
        lastAt = System.currentTimeMillis()
        lastNote = buildString {
            if (background) append("app ở nền")
            if (screenOff) append(if (isEmpty()) "màn hình tắt" else " · màn hình tắt")
            if (isEmpty()) append("app hiển thị, màn hình bật")
        }

        Phase0State.proximity.value = describe().copy(
            distanceCm = distance,
            near = latch.near,
            eventsTotal = total,
            eventsWhileBackground = whileBackground,
            eventsWhileScreenOff = whileScreenOff,
            lastEventAtMs = lastAt,
            lastEventNote = lastNote,
            monitoring = true
        )

        // Chỉ ghi log khi trạng thái đổi, hoặc khi khoảng cách đổi rõ — tránh ngập log.
        if (changed) {
            DiagnosticLogger.log(
                "PROX",
                "[$source] ${if (latch.near) "GẦN" else "XA"} ở ${fmt(distance)} cm",
                lastNote
            )
        } else if (!ProximityLatch.isBinary(maxRange) && distance > 0f) {
            DiagnosticLogger.log("PROX", "[$source] đo được ${fmt(distance)} cm", lastNote)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun fmt(value: Float) = String.format(java.util.Locale.US, "%.1f", value)
}
