package vn.duymoicode.handcontrol.service

import android.accessibilityservice.AccessibilityService
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Size
import android.view.Gravity
import android.view.WindowManager
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import vn.duymoicode.handcontrol.R
import vn.duymoicode.handcontrol.accessibility.HandControlAccessibilityService
import vn.duymoicode.handcontrol.accessibility.TouchDragController
import vn.duymoicode.handcontrol.camera.ServiceLifecycleOwner
import vn.duymoicode.handcontrol.data.Phase0State
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.gesture.GateAction
import vn.duymoicode.handcontrol.gesture.GateState
import vn.duymoicode.handcontrol.gesture.GateStateMachine
import vn.duymoicode.handcontrol.gesture.OpenPalmDetector
import vn.duymoicode.handcontrol.gesture.PinchGate
import vn.duymoicode.handcontrol.gesture.PinchState
import vn.duymoicode.handcontrol.interaction.PointerMapper
import vn.duymoicode.handcontrol.interaction.PointerSmoother
import vn.duymoicode.handcontrol.interaction.PreviewTransform
import vn.duymoicode.handcontrol.interaction.ScreenMetrics
import vn.duymoicode.handcontrol.overlay.PointerOverlayView
import vn.duymoicode.handcontrol.settings.PointerSettings
import vn.duymoicode.handcontrol.tracking.HandPointerEngine
import vn.duymoicode.handcontrol.tracking.HandSample
import java.util.concurrent.Executors

/**
 * Con trỏ tay + chế độ chờ cảm biến tiệm cận, **gói trong một service duy nhất**.
 *
 * Vì sao gộp: service foreground khai báo `camera|specialUse` và được bật khi app còn hiển thị thì
 * mới có quyền mở camera lúc chạy nền. Tách thành 2 service (chờ cảm biến → bật service con trỏ)
 * sẽ bị Android 14/15 chặn mở camera từ tiến trình vừa khởi động ở nền.
 *
 * Luồng trạng thái nằm trong [GateStateMachine] (đã test riêng):
 *   OFF → STANDBY (chờ cảm biến, camera TẮT)
 *      → CHECKING (cảm biến GẦN: mở camera, 5 giây, 2 khung/giây, cần thấy tay xoè 2 khung liên tiếp)
 *      → ACTIVE (con trỏ chạy) → mất tay 5 giây → CLOSE_CAMERA → STANDBY
 *
 * Lớp phủ là **ô vuông nhỏ 130 dp** dời bằng layoutParams.x/y: không thể chặn cảm ứng toàn màn hình
 * (đó là lỗi "bật quyền hiển thị là màn hình chính không chạm được").
 */
class HandPointerService : Service(), SensorEventListener {

    private val main = Handler(Looper.getMainLooper())

    /** Giữ CPU thức khi đang chờ để ROM không đóng băng tiến trình (cảm biến vẫn được giao sự kiện). */
    private var standbyWakeLock: android.os.PowerManager.WakeLock? = null
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "handcontrol-pointer").apply { priority = Thread.NORM_PRIORITY }
    }
    // LifecycleOwner dùng MỘT lần cho một lần mở camera: sau DESTROYED không thể quay lại
    // STARTED, nên mỗi lần mở camera phải tạo instance mới (xem startCamera).
    private var owner = ServiceLifecycleOwner()

    private var windowManager: WindowManager? = null
    private var overlay: PointerOverlayView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var engine: HandPointerEngine? = null
    private var cameraOpen = false

    private val pinchGate = PinchGate()
    private val middleGate = PinchGate(enterRatio = 0.34f, releaseRatio = 0.52f)
    private val ringGate = PinchGate(enterRatio = 0.42f, releaseRatio = 0.60f)
    private val pinkyGate = PinchGate(enterRatio = 0.46f, releaseRatio = 0.64f)

    private val smoother = PointerSmoother()

    private val gate = GateStateMachine(checkWindowMs = CHECK_WINDOW_MS)

    private var screenWidth = 0
    private var screenHeight = 0
    private var taps = 0
    private var frames = 0L
    private var lastFpsAt = 0L
    private var currentFps = 0f
    private var lastSampleAt = 0L

    /** Mốc khung hình GẦN NHẤT camera giao vào (khác lastSampleAt = mốc có kết quả model). */
    @Volatile
    private var lastCameraFrameAt = 0L
    private var lastArmFrameAt = 0L

    private var drag: TouchDragController? = null
    private var dragStartedAt = 0L
    private var dragRawX0 = 0f
    private var dragRawY0 = 0f
    private var dragScreenX0 = 0f
    private var dragScreenY0 = 0f

    private var sensorManager: SensorManager? = null
    private var proximity: Sensor? = null
    private var nearNow = false
    private var heartbeat: Runnable? = null
    private var ticker: Runnable? = null
    private var eventsChannelReady = false

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        isRunning = true
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        startForegroundNow()
        Phase0State.pointerRunning.value = true
    }

    /**
     * Người dùng vuốt app khỏi danh sách gần đây: **không** dừng service để chế độ chờ cảm biến
     * vẫn hoạt động (đúng yêu cầu "app bị kill vẫn gọi được con trỏ"). Chỉ dừng khi người dùng
     * bấm Tắt hoặc tắt chế độ chờ.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        DiagnosticLogger.log(
            "GATE", "app bị vuốt khỏi gần đây",
            "chạy nền=${PointerSettings.isBackgroundEnabled(this)} · standby=${PointerSettings.isStandbyOn(this)} · thủ công=${PointerSettings.isPointerOn(this)}"
        )
        // Con trỏ bật thủ công KHÔNG sống qua kill — đúng ý người dùng "kill app là tắt".
        if (PointerSettings.isPointerOn(this) && !PointerSettings.isStandbyOn(this)) {
            DiagnosticLogger.log("POINTER", "app bị kill → tắt con trỏ thủ công")
            PointerSettings.setPointerOn(this, false)
            shutdown()
            return
        }
        if (PointerSettings.isBackgroundEnabled(this)) {
            // ROM có thể gỡ listener cảm biến khi vuốt app → đăng ký lại NGAY để chế độ chờ
            // vẫn nhận sự kiện tiệm cận mà không cần người dùng vuốt thông báo để "kích hoạt lại".
            ensureSensorListening()
            updateNotification("Đang chạy nền · chờ cảm biến tiệm cận")
            StandbyWatchdog.schedule(this)
            StandbyWatchdog.scheduleSoon(this, 5_000L)
        }
    }

    override fun onDestroy() {
        isRunning = false
        stopHeartbeat()
        stopTicker()
        DiagnosticLogger.log(
            "GATE",
            "SERVICE BỊ HUỶ",
            "state=${gate.state} · camera=$cameraOpen"
        )
        drag?.abort("service bị huỷ")
        drag = null
        TouchDragController.releaseAny()
        runCatching { analysis?.clearAnalyzer() }
        runCatching { provider?.unbindAll() }
        owner.stop()
        runCatching { engine?.stop() }
        runCatching { sensorManager?.unregisterListener(this) }
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdown()
                return START_NOT_STICKY
            }
            ACTION_ARM -> {
                enterStandby()
                return START_STICKY
            }
            ACTION_TAP_TOGGLE -> {
                PointerSettings.init(this)
                val next = !PointerSettings.config.value.touchEnabled
                PointerSettings.setTouchEnabled(next)
                DiagnosticLogger.log("POINTER", "chạm ngón = nhấn: ${if (next) "BẬT" else "TẮT"}")
                return START_STICKY
            }
            null -> {
                // Hệ thống phát lại intent rỗng (START_STICKY). KHÔNG được giết service ở đây:
                // trước đây nhánh này stopNow() nên con trỏ thủ công chết sau ~5 giây.
                PointerSettings.init(this)
                when {
                    PointerSettings.isStandbyOn(this) -> enterStandby()
                    PointerSettings.isPointerOn(this) -> startPointer()
                    else -> stopNow()
                }
                return START_STICKY
            }
            else -> {
                // ACTION_START: bật con trỏ thủ công. Chế độ chờ phải tắt trước (hai chế độ loại trừ).
                PointerSettings.init(this)
                if (PointerSettings.isStandbyOn(this)) {
                    // Đang chờ thì không bật thủ công đè — UI đã chặn, đây là chốt cuối.
                    DiagnosticLogger.log("GATE", "đang chờ cảm biến → không bật con trỏ thủ công")
                    enterStandby()
                } else {
                    startPointer()
                }
                return START_STICKY
            }
        }
        return START_STICKY
    }

    // ------------------------------------------------------------------ con trỏ thường

    private fun startPointer() {
        PointerSettings.init(this)
        // Đã chạy rồi thì không dựng lại (ROM phát lại intent rỗng rất thường xuyên).
        if (Phase0State.pointer.value.active && cameraOpen) {
            PointerSettings.setPointerOn(this, true)
            return
        }
        readScreenSize()
        // Bật con trỏ bằng nút: KHÔNG dùng cảm biến trong lúc điều khiển thủ công.
        pauseGateForManual()
        // Nhớ chế độ thủ công riêng: sống cùng app, kill app là tắt (khác chế độ chờ).
        PointerSettings.setPointerOn(this, true)
        if (!Settings.canDrawOverlays(this)) {
            DiagnosticLogger.log("POINTER", "THIẾU quyền hiển thị trên ứng dụng khác → không vẽ được con trỏ")
            Phase0State.pointer.value = Phase0State.pointer.value.copy(
                active = false,
                error = "chưa cấp quyền hiển thị trên ứng dụng khác"
            )
            PointerSettings.setPointerOn(this, false)
            return
        }
        addOverlay()
        startCamera()
        startTicker()
        Phase0State.pointer.value = Phase0State.pointer.value.copy(active = true, error = null)
        val config = PointerSettings.config.value
        DiagnosticLogger.log(
            "POINTER",
            "con trỏ đang bật",
            "màn ${screenWidth}×${screenHeight} · nhạy ${config.gain}× · " +
                "chạm=${if (config.touchEnabled) "bật" else "tắt"} · " +
                "gương=${config.mirrorPreview} · xoay180=${config.rotate180}"
        )
    }

    // ------------------------------------------------------------------ chế độ chờ

    /** Tạm ngưng chế độ chờ (giữ nguyên cờ đã bật để tắt con trỏ xong quay lại chờ). */
    private fun pauseGateForManual() {
        gate.suspend()
        // Bật con trỏ thủ công = không dùng cảm biến nữa → cờ "chờ" phải tắt theo,
        // nếu không UI/khởi động lại sẽ tưởng vẫn đang chờ mà thực tế gate đang OFF.
        PointerSettings.setStandbyOn(this, false)
        nearNow = false
        runCatching { sensorManager?.unregisterListener(this) }
        stopTicker()
        DiagnosticLogger.log("GATE", "chế độ chờ tạm ngưng (đang điều khiển thủ công)")
    }

    private fun enterStandby() {
        PointerSettings.init(this)
        readScreenSize()
        // Gọi lại khi đã ở chế độ chờ (ví dụ UI tự phục hồi) → chỉ đồng bộ, không dựng lại từ đầu.
        if (gate.state == GateState.STANDBY) {
            ensureSensorListening()
            startHeartbeat()
            updateNotification("Đang chờ cảm biến tiệm cận… (camera tắt)")
            Phase0State.gate.value = "chờ cảm biến"
            return
        }
        gate.start()
        PointerSettings.setStandbyOn(this, true)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        proximity = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (proximity == null) {
            DiagnosticLogger.log("GATE", "máy không có cảm biến tiệm cận → tắt chế độ chờ")
            Phase0State.gate.value = "không có cảm biến"
            stopNow()
            return
        }
        ensureSensorListening()
        acquireStandbyWakeLock()
        startHeartbeat()
        updateNotification("Đang chờ cảm biến tiệm cận… (camera tắt)")
        Phase0State.gate.value = "chờ cảm biến"
        Phase0State.pointer.value = vn.duymoicode.handcontrol.data.PointerSnapshot()
        DiagnosticLogger.log(
            "GATE",
            "chế độ chờ bật (camera tắt)",
            "cảm biến ${proximity?.name} · maxRange ${proximity?.maximumRange}"
        )
    }

    private fun ensureSensorListening() {
        val manager = sensorManager ?: (getSystemService(Context.SENSOR_SERVICE) as SensorManager)
        sensorManager = manager
        val sensor = proximity ?: manager.getDefaultSensor(Sensor.TYPE_PROXIMITY) ?: return
        proximity = sensor
        runCatching { manager.unregisterListener(this) }
        if (!manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
            DiagnosticLogger.log("GATE", "KHÔNG đăng ký được cảm biến")
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        try {
            if (gate.state != GateState.STANDBY) {
                // Tự phục hồi: còn bật chế độ chờ mà máy trạng thái đang OFF (ví dụ trước đó
                // bật con trỏ thủ công) thì bật lại ngay, không im lặng bỏ qua sự kiện.
                if (PointerSettings.isStandbyOn(this) && gate.state == GateState.OFF) {
                    DiagnosticLogger.log("GATE", "cảm biến tới khi gate OFF → tự bật lại chế độ chờ")
                    enterStandby()
                }
                if (gate.state != GateState.STANDBY) {
                    DiagnosticLogger.log("GATE", "bỏ qua cảm biến · state=${gate.state}")
                    return
                }
            }
            val max = proximity?.maximumRange ?: 5f
            val value = event.values.firstOrNull() ?: return
            val threshold = minOf(4f, max * 0.6f)
            val isNear = value < threshold
            if (isNear && !nearNow) {
                nearNow = true
                execute(gate.proximityNear(SystemClock.uptimeMillis()))
            } else if (!isNear) {
                nearNow = false
                gate.proximityFar()
            }
        } catch (t: Throwable) {
            DiagnosticLogger.log("GATE", "LỖI xử lý cảm biến", "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onBind(intent: Intent?): IBinder? = null

    /** Thực thi hành động do máy trạng thái trả về — nơi DUY NHẤT mở/đóng camera. */
    private fun execute(actions: List<GateAction>) {
        if (actions.isEmpty()) return
        // CameraX + LifecycleRegistry yêu cầu main thread ("setCurrentState must be called on the
        // main thread"). onSample/onLost đến từ thread của MediaPipe nên phải chuyển sang main.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { execute(actions) }
            return
        }
        for (action in actions) {
            when (action) {
                GateAction.OPEN_CAMERA -> {
                    if (screenWidth <= 0 || screenHeight <= 0) readScreenSize()
                    if (!cameraOpen) startCamera()
                    startTicker()
                    Phase0State.gate.value = "kiểm tra tay (5s)"
                    updateNotification("Đang kiểm tra tay trước camera (5 giây)…")
                    DiagnosticLogger.log("GATE", "tiệm cận kích hoạt → mở camera kiểm tra tay xoè")
                    val openedAt = SystemClock.uptimeMillis()
                    main.postDelayed({
                        // Không có khung nào sau 1,5 s ⇒ camera bị hệ thống chặn (service vừa được
                        // khởi động lại ở nền thì Android 14+ không cấp quyền "while-in-use").
                        if (cameraOpen && lastCameraFrameAt < openedAt) {
                            DiagnosticLogger.log("GATE", "camera không trả khung → cần mở app")
                            Phase0State.pointer.value =
                                Phase0State.pointer.value.copy(active = false, error = "camera bị chặn khi chạy nền")
                            // Trả về chờ trước, rồi mới đặt cảnh báo — nếu đặt trước sẽ bị
                            // enterStandby() ghi đè thành "chờ cảm biến" và người dùng không biết lý do.
                            closeCamera()
                            gate.stop()
                            enterStandby()
                            Phase0State.gate.value = "cần mở app để bật camera"
                            runCatching { notifyCameraBlocked() }
                        }
                    }, CAMERA_FIRST_FRAME_MS)
                }
                GateAction.SHOW_OVERLAY -> addOverlay()
                GateAction.CLOSE_CAMERA -> closeCamera()
                GateAction.REMOVE_OVERLAY -> closeOverlayNow()
                GateAction.ACTIVATED -> {
                    Phase0State.gate.value = "đã kích hoạt"
                    Phase0State.pointer.value = Phase0State.pointer.value.copy(active = true, error = null)
                    updateNotification("Đã kích hoạt con trỏ · đưa tay để điều khiển")
                    notifyActivated()
                    lastSampleAt = SystemClock.uptimeMillis()
                    startTicker()
                    DiagnosticLogger.log("GATE", "KÍCH HOẠT con trỏ", "state=${gate.state}")
                }
                GateAction.BACK_TO_WAITING -> {
                    stopTicker()
                    Phase0State.gate.value = "chờ cảm biến"
                    ensureSensorListening()
                    updateNotification("Đang chờ cảm biến tiệm cận… (camera tắt)")
                    DiagnosticLogger.log("GATE", "quay lại chờ cảm biến", "state=${gate.state}")
                }
            }
        }
    }

    /** Nhịp 1 giây để máy trạng thái xử lý hết hạn cửa sổ 5 giây. */
    private fun startTicker() {
        stopTicker()
        val r = object : Runnable {
            override fun run() {
                val now = SystemClock.uptimeMillis()
                // Chế độ thủ công: gate OFF nhưng vẫn cần ẩn con trỏ khi bỏ tay.
                val manual = PointerSettings.isPointerOn(this@HandPointerService) &&
                    !PointerSettings.isStandbyOn(this@HandPointerService)
                if (manual) {
                    if (now - lastSampleAt > POINTER_HIDE_MS) hidePointerIfShown()
                    main.postDelayed(this, 500L)
                    return
                }
                when (gate.state) {
                    GateState.CHECKING -> execute(gate.tick(now))
                    GateState.ACTIVE -> {
                        // Không có khung mới trong 400 ms = đã bỏ tay: ẩn con trỏ NGAY,
                        // sau đó máy trạng thái mới đếm đủ 5 giây để đóng camera.
                        if (now - lastSampleAt > POINTER_HIDE_MS) hidePointerIfShown()
                        if (now - lastSampleAt > SAMPLE_STALE_MS) execute(gate.handLost(now))
                    }
                    else -> {
                        stopTicker()
                        return
                    }
                }
                main.postDelayed(this, 500L)
            }
        }
        ticker = r
        main.postDelayed(r, 500L)
    }

    private fun stopTicker() {
        ticker?.let { main.removeCallbacks(it) }
        ticker = null
    }

    private fun startHeartbeat() {
        stopHeartbeat()
        val r = object : Runnable {
            override fun run() {
                val a11y = HandControlAccessibilityService.instance != null
                DiagnosticLogger.log(
                    "GATE",
                    "nhịp chờ",
                    "state=${gate.state} · camera=${if (cameraOpen) "mở" else "tắt"} · " +
                        "trợ năng=${if (a11y) "đã nối" else "CHƯA NỐI"} · overlay=${overlay != null}"
                )
                updateNotification(
                    "Chờ cảm biến · ${gate.state} · trợ năng ${if (a11y) "OK" else "CHƯA BẬT"}"
                )
                main.postDelayed(this, 15_000L)
            }
        }
        heartbeat = r
        main.postDelayed(r, 15_000L)
    }

    private fun stopHeartbeat() {
        heartbeat?.let { main.removeCallbacks(it) }
        heartbeat = null
    }

    // ------------------------------------------------------------------ camera

    private fun startCamera() {
        if (cameraOpen && analysis != null) return
        val existing = this.engine
        val engine = if (existing != null && existing.isReady) existing else HandPointerEngine(
            context = this,
            onSample = { sample -> onSample(sample) },
            onLost = { onHandLost() }
        )
        if (!engine.start()) {
            Phase0State.pointer.value = Phase0State.pointer.value.copy(
                active = false,
                error = "không nạp được model bàn tay"
            )
            DiagnosticLogger.log("POINTER", "KHÔNG nạp được model")
            return
        }
        this.engine = engine

        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            runCatching {
                val cameraProvider = future.get()
                provider = cameraProvider
                cameraProvider.unbindAll()
                val selector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
                val useCase = ImageAnalysis.Builder()
                    .setResolutionSelector(selector)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    // YUV_420_888 là định dạng GỐC của cảm biến: RGBA buộc camera chuyển đổi
                    // thêm và trên nhiều máy bị ghìm tốc độ (~15 fps) dù CPU nhàn rỗi.
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                    .build()
                    .also { it.setAnalyzer(executor) { image -> onFrame(image) } }
                analysis = useCase
                // LifecycleRegistry đã DESTROYED thì không thể STARTED lại → tạo mới mỗi lần mở.
                owner = ServiceLifecycleOwner()
                owner.start()
                cameraProvider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, useCase)
                cameraOpen = true
                DiagnosticLogger.log("POINTER", "camera trước đã mở")
            }.onFailure { error ->
                val message = "${error.javaClass.simpleName}: ${error.message}".take(160)
                Phase0State.pointer.value = Phase0State.pointer.value.copy(active = false, error = message)
                DiagnosticLogger.log("POINTER", "MỞ CAMERA THẤT BẠI", message)
                updateNotification("Không mở được camera: $message")
                Phase0State.gate.value = "lỗi camera"
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun closeCamera() {
        try {
            runCatching { analysis?.clearAnalyzer() }
            runCatching { analysis = null }
            runCatching { provider?.unbindAll() }
            runCatching { provider = null }
            runCatching { owner.stop() }
            // KHÔNG đóng model ở đây: đóng/mở graph MediaPipe liên tục sinh lỗi
            // "task graph hasn't been successfully started" và làm camera mất khung.
            // Model chỉ được đóng khi service dừng hẳn (stopNow).
        } catch (t: Throwable) {
            DiagnosticLogger.log("GATE", "LỖI khi đóng camera", "${t.javaClass.simpleName}: ${t.message}")
        } finally {
            analysis = null
            provider = null
            cameraOpen = false
            drag?.abort("đóng camera")
            drag = null
            TouchDragController.releaseAny()
            pinchGate.reset()
            middleGate.reset()
        ringGate.reset()
        pinkyGate.reset()
            smoother.reset()
            main.post {
                overlay?.let { runCatching { windowManager?.removeView(it) } }
                overlay = null
                layoutParams = null
            }
            Phase0State.pointer.value = vn.duymoicode.handcontrol.data.PointerSnapshot()
            DiagnosticLogger.log("GATE", "camera đã đóng", "state=${gate.state}")
        }
    }

    private fun onFrame(image: ImageProxy) {
        lastCameraFrameAt = SystemClock.uptimeMillis()
        // Trong cửa sổ kiểm tra: 2 khung/giây là đủ để thấy tay xoè, rất nhẹ pin.
        if (gate.state == GateState.CHECKING) {
            val nowMs = SystemClock.uptimeMillis()
            if (nowMs - lastArmFrameAt < ARM_FRAME_INTERVAL_MS) {
                image.close()
                return
            }
            lastArmFrameAt = nowMs
        }
        try {
            frames++
            val now = SystemClock.uptimeMillis()
            if (now - lastFpsAt >= 1_000L) {
                currentFps = if (lastFpsAt == 0L) 0f else (frames * 1000f / (now - lastFpsAt))
                frames = 0
                lastFpsAt = now
            }
            engine?.submit(image)
        } finally {
            image.close()
        }
    }

    // ------------------------------------------------------------------ khung hình

    private fun onSample(sample: HandSample) {
        try {
            handleSample(sample)
        } catch (t: Throwable) {
            DiagnosticLogger.log("POINTER", "LỖI xử lý khung hình", "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    private fun handleSample(sample: HandSample) {
        lastSampleAt = sample.atMs
        val config = PointerSettings.config.value

        // Chế độ THỦ CÔNG: gate đã suspend (state=OFF) nhưng vẫn phải vẽ con trỏ.
        // Trước đây return sớm ở đây nên camera mở mà không có con trỏ.
        val manual = PointerSettings.isPointerOn(this) && !PointerSettings.isStandbyOn(this)

        // Ở cửa sổ kiểm tra: chỉ hỏi "tay có xoè không", chưa vẽ con trỏ, chưa bơm chạm.
        if (!manual && gate.state == GateState.CHECKING) {
            val palm = OpenPalmDetector.check(sample.points)
            execute(gate.frame(palm.open, sample.atMs))
            if (gate.state != GateState.ACTIVE) return
        }
        if (!manual) {
            if (gate.state != GateState.ACTIVE) return
            gate.handSeen(sample.atMs)
        }

        val transform = PreviewTransform(
            previewMirror = config.mirrorPreview,
            skeletonMirror = config.mirrorSkeleton,
            rotate180 = config.rotate180
        )
        val (ux, uy) = transform.mapLandmark(sample.x, sample.y)
        val gain = PointerMapper.regionForGain(config.gain)
        val cu = ((ux - (1f - gain) / 2f) / gain).coerceIn(0f, 1f)
        val cv = ((uy - (1f - gain) / 2f) / gain).coerceIn(0f, 1f)
        val margin = marginPx()
        val (pxRaw, pyRaw) = PointerMapper.screenFromNormalized(
            u = cu,
            v = cv,
            widthPx = screenWidth.toFloat(),
            heightPx = screenHeight.toFloat(),
            marginPx = margin
        )
        val px = pxRaw
        val py = pyRaw
        val (sx, sy) = smoother.update(px, py, sample.atMs)

        pinchGate.enterRatio = config.pinchEnter
        pinchGate.releaseRatio = config.pinchEnter * PointerSettings.PINCH_RELEASE_FACTOR
        middleGate.enterRatio = config.pinchEnter * 1.15f
        middleGate.releaseRatio = config.pinchEnter * PointerSettings.PINCH_RELEASE_FACTOR * 1.15f
        ringGate.enterRatio = config.pinchEnter * 1.30f
        ringGate.releaseRatio = config.pinchEnter * PointerSettings.PINCH_RELEASE_FACTOR * 1.30f
        pinkyGate.enterRatio = config.pinchEnter * 1.45f
        pinkyGate.releaseRatio = config.pinchEnter * PointerSettings.PINCH_RELEASE_FACTOR * 1.45f

        // NGÓN TRỎ + NGÓN GIỮA: giữ đúng hành vi build 42 (mỗi ngón dùng tỉ lệ thật của nó,
        // không bị ngón khác "giành" — đây là lý do kéo/thả bị huỷ ở bản 43).
        val transition = pinchGate.update(sample.pinchRatio)
        val middleTransition = middleGate.update(sample.middleRatio)

        // ÁP ÚT + ÚT: chỉ xét khi trỏ và giữa đều KHÔNG nhấn, và chỉ một trong hai được chọn
        // (tỉ lệ nhỏ hơn thắng). Nhờ vậy hai ngón mới không thể chen vào lúc đang kéo.
        val freeForNewFingers = middleTransition.state != PinchState.PRESSED &&
            transition.state != PinchState.PRESSED
        val ringWins = freeForNewFingers && sample.ringRatio <= sample.pinkyRatio
        val pinkyWins = freeForNewFingers && sample.pinkyRatio < sample.ringRatio
        val ringTransition = ringGate.update(if (ringWins) sample.ringRatio else 1f)
        val pinkyTransition = pinkyGate.update(if (pinkyWins) sample.pinkyRatio else 1f)

        // Màu con trỏ theo ngón đang nhấn: 1 trỏ · 2 giữa · 3 áp út · 4 út.
        val activeFinger = when {
            ringTransition.state == PinchState.PRESSED -> 3
            pinkyTransition.state == PinchState.PRESSED -> 4
            middleTransition.state == PinchState.PRESSED -> 2
            transition.state == PinchState.PRESSED -> 1
            transition.state == PinchState.CANDIDATE -> 1
            else -> 0
        }

        main.post {
            // Camera có thể đã đóng trong lúc khung này đang xử lý → không được bật lại trạng thái.
            // Chế độ thủ công: gate OFF là bình thường, vẫn phải vẽ.
            if (!manual && gate.state != GateState.ACTIVE) return@post
            if (overlay == null) addOverlay()
            moveOverlay(sx, sy, transition.state, activeFinger)
            Phase0State.pointer.value = Phase0State.pointer.value.copy(
                active = true,
                handSeen = true,
                fps = currentFps,
                pinch = transition.state.name,
                pinchRatio = sample.pinchRatio,
                taps = taps,
                x = sx,
                y = sy
            )
        }

        if (!config.touchEnabled) {
            drag?.abort("đang tắt chạm")
            drag = null
            return
        }

        val service = HandControlAccessibilityService.instance

        // NGÓN GIỮA = giữ / kéo / cuộn
        if (middleTransition.pressedEdge) {
            if (service == null) {
                DiagnosticLogger.log("POINTER", "giữ ngón giữa nhưng CHƯA BẬT trợ năng")
            } else if (drag?.isDown != true) {
                val controller = TouchDragController(service)
                drag = controller
                dragStartedAt = SystemClock.uptimeMillis()
                dragScreenX0 = sx
                dragScreenY0 = sy
                controller.down(sx, sy) { ok -> if (!ok) drag = null }
                DiagnosticLogger.log("POINTER", "GIỮ XUỐNG (ngón giữa)", "(${sx.toInt()}, ${sy.toInt()})")
            }
        } else if (middleTransition.state == PinchState.PRESSED) {
            val (gx, gy) = PointerMapper.applyDragGain(
                anchorX = dragScreenX0,
                anchorY = dragScreenY0,
                x = px,
                y = py,
                gain = config.dragGain,
                widthPx = screenWidth.toFloat(),
                heightPx = screenHeight.toFloat()
            )
            drag?.move(gx, gy)
        }
        if (middleTransition.releasedEdge) {
            val controller = drag
            drag = null
            val held = SystemClock.uptimeMillis() - dragStartedAt
            controller?.release()
            DiagnosticLogger.log(
                "POINTER",
                "NHẢ (ngón giữa)",
                "giữ $held ms · đi ${(controller?.travelledPx ?: 0f).toInt()} px"
            )
        }

        // NGÓN ÁP ÚT = TRỞ VỀ
        if (ringTransition.pressedEdge) {
            if (service == null) {
                DiagnosticLogger.log("POINTER", "áp út (trở về) nhưng CHƯA BẬT trợ năng")
            } else {
                val ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
                DiagnosticLogger.log("POINTER", "TRỞ VỀ (ngón áp út)", if (ok) "đã gửi" else "KHÔNG gửi được")
            }
        }

        // NGÓN ÚT = HOME
        if (pinkyTransition.pressedEdge) {
            if (service == null) {
                DiagnosticLogger.log("POINTER", "út (home) nhưng CHƯA BẬT trợ năng")
            } else {
                val ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                DiagnosticLogger.log("POINTER", "HOME (ngón út)", if (ok) "đã gửi" else "KHÔNG gửi được")
            }
        }

        // NGÓN TRỎ = một cú nhấn
        if (transition.pressedEdge) {
            if (service == null) {
                DiagnosticLogger.log("POINTER", "nhấn ngón trỏ nhưng CHƯA BẬT trợ năng")
            } else {
                taps++
                service.injector.tap(sx, sy)
                DiagnosticLogger.log(
                    "POINTER",
                    "NHẤN (ngón trỏ)",
                    "(${sx.toInt()}, ${sy.toInt()}) · tỉ lệ ${"%.2f".format(sample.pinchRatio)}"
                )
            }
        }
    }

    /** Ẩn con trỏ ngay (chỉ ẩn, chưa đóng camera). */
    private fun hidePointerIfShown() {
        if (overlay?.isPointerVisible != true) return
        pinchGate.reset()
        middleGate.reset()
        ringGate.reset()
        pinkyGate.reset()
        smoother.reset()
        main.post { overlay?.hide() }
        Phase0State.pointer.value = Phase0State.pointer.value.copy(handSeen = false, pinch = "IDLE")
    }

    /** Mất tay: máy trạng thái quyết định khi nào đóng camera và quay lại chờ. */
    private fun onHandLost() {
        try {
            val actions = gate.handLost(SystemClock.uptimeMillis())
            if (actions.isNotEmpty()) execute(actions)
            if (!(overlay?.isPointerVisible ?: false)) return
            pinchGate.reset()
            middleGate.reset()
        ringGate.reset()
        pinkyGate.reset()
            smoother.reset()
            main.post { overlay?.hide() }
            Phase0State.pointer.value = Phase0State.pointer.value.copy(handSeen = false, pinch = "IDLE")
        } catch (t: Throwable) {
            DiagnosticLogger.log("GATE", "LỖI xử lý mất tay", "${t.javaClass.simpleName}: ${t.message}")
        }
    }

    // ------------------------------------------------------------------ lớp phủ

    private fun addOverlay() {
        if (overlay != null) return
        val view = PointerOverlayView(this)
        view.setWindowPx(metrics.pointerWindowPx())
        val size = view.sizePx()
        val params = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // Ô nhỏ + không nhận chạm + không nhận phím ⇒ không thể chặn cảm ứng toàn màn hình.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        runCatching {
            windowManager?.addView(view, params)
            layoutParams = params
            overlay = view
        }.onFailure {
            DiagnosticLogger.log("POINTER", "KHÔNG thêm được lớp phủ", "${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun moveOverlay(x: Float, y: Float, state: PinchState, finger: Int = 0) {
        val view = overlay ?: return
        val params = layoutParams ?: return
        val size = view.sizePx()
        // Hệ thống không cho cửa sổ ra ngoài màn hình → tự kẹp, rồi vẽ con trỏ ở toạ độ cục bộ
        // để điểm vẫn chạm đúng mép (nếu vẽ ở tâm ô thì con trỏ dừng cách mép nửa ô).
        val maxX = (screenWidth - size).coerceAtLeast(0)
        val maxY = (screenHeight - size).coerceAtLeast(0)
        val winX = (x - size / 2f).toInt().coerceIn(0, maxX)
        val winY = (y - size / 2f).toInt().coerceIn(0, maxY)
        val localX = (x - winX).coerceIn(0f, size.toFloat())
        val localY = (y - winY).coerceIn(0f, size.toFloat())
        view.moveLocal(localX, localY, state, finger)
        if (winX == params.x && winY == params.y) return
        params.x = winX
        params.y = winY
        runCatching { windowManager?.updateViewLayout(view, params) }
    }

    // ------------------------------------------------------------------ thông báo

    private fun startForegroundNow() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Con trỏ tay", NotificationManager.IMPORTANCE_LOW)
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hand)
            .setContentTitle("Con trỏ tay")
            .setContentText("Đưa tay trước camera")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hand)
            .setContentTitle("Hand Control · con trỏ")
            .setContentText(text)
            // Thông báo THƯỜNG TRỰC: người dùng biết app đang chạy nền và không tắt được.
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openAppIntent())
            .setDeleteIntent(republishIntent())
            .build()
        runCatching { manager.notify(NOTIF_ID, notification) }
    }

    /** Bấm vào thông báo → mở app. */
    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, Class.forName("vn.duymoicode.handcontrol.MainActivity"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getActivity(this, 0, intent, flags)
    }

    /**
     * Android 13+ cho phép vuốt bỏ thông báo của foreground service. Ta đăng lại ngay để thông báo
     * luôn hiện diện (đúng yêu cầu "không thể xoá"), vẫn giữ service chạy.
     */
    private fun republishIntent(): PendingIntent {
        val intent = Intent(this, NotificationRepostReceiver::class.java)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(this, 1, intent, flags)
    }

    /** Camera bị chặn khi service sống ở nền: báo để người dùng mở app một lần. */
    private fun notifyCameraBlocked() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hand)
            .setContentTitle("Hand Control · cần mở app")
            .setContentText("Camera bị chặn khi chạy nền — chạm để mở app và bật lại con trỏ")
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent())
            .build()
        runCatching { manager.notify(NOTIF_ID, notification) }
    }

    private fun notifyActivated() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !eventsChannelReady) {
            manager.createNotificationChannel(
                NotificationChannel(EVENTS_CHANNEL, "Kích hoạt con trỏ", NotificationManager.IMPORTANCE_HIGH)
                    .apply { description = "Báo khi con trỏ tay được bật" }
            )
            eventsChannelReady = true
        }
        val a11y = HandControlAccessibilityService.instance != null
        val touchOn = PointerSettings.config.value.touchEnabled
        val detail = when {
            !a11y -> "Thấy tay xoè nhưng CHƯA BẬT trợ năng → bấm sẽ không ăn"
            !touchOn -> "Đã bật con trỏ nhưng 'chạm ngón = nhấn' đang TẮT"
            else -> "Đã thấy tay xoè · đưa tay để điều khiển"
        }
        val builder = NotificationCompat.Builder(this, EVENTS_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_hand)
            .setContentTitle("Đã kích hoạt con trỏ")
            .setContentText(detail)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(8000)
        if (!a11y) {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pending = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Bật trợ năng", pending)
        }
        runCatching { manager.notify(EVENTS_NOTIFICATION_ID, builder.build()) }
    }

    // ------------------------------------------------------------------ tiện ích

    private var metrics: ScreenMetrics = ScreenMetrics(0, 0, 0f)

    /**
     * Đọc kích thước **thật** của màn hình (gồm cả vùng thanh trạng thái / tai thỏ) và mật độ điểm ảnh.
     * Dùng `currentWindowMetrics` từ API 30; máy cũ hơn thì lấy `displayMetrics`.
     */
    private fun readScreenSize() {
        val density = resources.displayMetrics.density
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = getSystemService(WindowManager::class.java)
            wm?.currentWindowMetrics?.bounds
        } else {
            null
        }
        val w = bounds?.width() ?: resources.displayMetrics.widthPixels
        val h = bounds?.height() ?: resources.displayMetrics.heightPixels
        applyMetrics(ScreenMetrics(w, h, density))
    }

    private fun applyMetrics(next: ScreenMetrics) {
        val rotated = !next.isSameSizeAs(metrics) && metrics.widthPx > 0
        metrics = next
        screenWidth = next.widthPx
        screenHeight = next.heightPx
        // Bộ lọc phải tính theo dp: máy 720p và 1440p cho cảm giác giống nhau.
        smoother.configure(
            deadZonePx = next.deadZonePx(),
            maxSpeedPxPerSec = next.maxTrackingSpeedPxPerSec()
        )
        overlay?.setWindowPx(next.pointerWindowPx())
        if (rotated) {
            DiagnosticLogger.log(
                "POINTER",
                "màn hình đổi kích thước",
                "${next.widthPx}×${next.heightPx} · density ${next.density}"
            )
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        readScreenSize()
    }

    private fun marginPx(): Float = metrics.marginPx()

    /**
     * Người dùng bấm "Tắt con trỏ".
     *
     * - Nếu chế độ chờ đang bật → **quay lại chế độ chờ** (đóng camera, nghe cảm biến tiếp),
     *   không tắt service. Trước đây tắt luôn service nên mất cả chế độ chờ và con trỏ bị "dính".
     * - Nếu không bật chờ → tắt hẳn.
     */
    private fun shutdown() {
        drag?.abort("tắt con trỏ")
        drag = null
        hidePointerNow()
        val backToStandby = PointerSettings.isStandbyOn(this)
        main.postDelayed({
            if (backToStandby) {
                closeCamera()
                closeOverlayNow()
                Phase0State.pointer.value = vn.duymoicode.handcontrol.data.PointerSnapshot()
                gate.stop()
                enterStandby()
                DiagnosticLogger.log("GATE", "tắt con trỏ → quay lại chờ cảm biến")
            } else {
                stopNow()
            }
        }, RELEASE_GRACE_MS)
    }

    private fun hidePointerNow() {
        runCatching { overlay?.hide() }
        Phase0State.pointer.value = vn.duymoicode.handcontrol.data.PointerSnapshot()
    }

    /** Gỡ lớp phủ ngay trên main thread (tránh cửa sổ "dính" trên màn hình). */
    private fun closeOverlayNow() {
        val view = overlay
        overlay = null
        layoutParams = null
        if (view == null) return
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { windowManager?.removeViewImmediate(view) }
        } else {
            main.post { runCatching { windowManager?.removeViewImmediate(view) } }
        }
    }

    private fun releaseStandbyWakeLock() {
        runCatching { standbyWakeLock?.takeIf { it.isHeld }?.release() }
        standbyWakeLock = null
    }

    private fun acquireStandbyWakeLock() {
        if (standbyWakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            standbyWakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "HandControl:standby")
                .apply { setReferenceCounted(false) }
            standbyWakeLock?.acquire()
            DiagnosticLogger.log("GATE", "giữ CPU thức khi chờ (để cảm biến không bị đóng băng)")
        }
    }

    private fun stopNow() {
        releaseStandbyWakeLock()
        if (PointerSettings.isBackgroundEnabled(this)) {
            // Service bị dừng (kể cả do hệ thống): hẹn kiểm tra lại để bật lại chế độ chờ.
            StandbyWatchdog.schedule(this)
        }
        execute(gate.stop())
        stopHeartbeat()
        stopTicker()
        runCatching { sensorManager?.unregisterListener(this) }
        PointerSettings.setStandbyOn(this, false)
        PointerSettings.setPointerOn(this, false)
        runCatching { analysis?.clearAnalyzer() }
        analysis = null
        runCatching { provider?.unbindAll() }
        provider = null
        runCatching { owner.stop() }
        runCatching { engine?.stop() }
        engine = null
        cameraOpen = false
        closeOverlayNow()
        runCatching { owner.stop() }
        executor.shutdown()
        Phase0State.pointer.value = vn.duymoicode.handcontrol.data.PointerSnapshot()
        Phase0State.gate.value = "tắt"
        Phase0State.pointerRunning.value = false
        DiagnosticLogger.log("POINTER", "đã tắt con trỏ")
        // Xoá MỌI thông báo liên quan (thường trực + thông báo kích hoạt) để không còn "Con trỏ tay"
        // treo lại sau khi tắt chế độ chờ.
        runCatching {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIF_ID)
            nm.cancel(EVENTS_NOTIFICATION_ID)
        }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { stopSelf() }
    }

    companion object {
        private const val CHANNEL_ID = "handcontrol.pointer"
        private const val EVENTS_CHANNEL = "handcontrol.pointer.events"
        private const val NOTIF_ID = 4101
        private const val EVENTS_NOTIFICATION_ID = 4102
        private const val RELEASE_GRACE_MS = 260L

        /** Cửa sổ kiểm tra tay sau khi cảm biến kích hoạt. */
        const val CHECK_WINDOW_MS = 5_000L

        /** 2 khung/giây trong cửa sổ kiểm tra (tiết kiệm pin). */
        private const val ARM_FRAME_INTERVAL_MS = 500L

        /** Không có khung hình mới trong bao lâu thì coi là mất tay. */
        private const val SAMPLE_STALE_MS = 700L

        /** Bỏ tay quá lâu thì ẩn con trỏ ngay (không chờ đủ 5 giây đóng camera). */
        private const val POINTER_HIDE_MS = 400L

        /** Chờ tối đa bao lâu cho khung hình đầu tiên sau khi mở camera. */
        private const val CAMERA_FIRST_FRAME_MS = 1_500L

        const val ACTION_ARM = "vn.duymoicode.handcontrol.POINTER_ARM"
        const val ACTION_START = "vn.duymoicode.handcontrol.POINTER_START"
        const val ACTION_STOP = "vn.duymoicode.handcontrol.POINTER_STOP"
        const val ACTION_TAP_TOGGLE = "vn.duymoicode.handcontrol.POINTER_TAP"

        @Volatile
        var isRunning = false
            private set

        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, HandPointerService::class.java).setAction(ACTION_START)
            )
        }

        /** Bật chế độ chờ cảm biến (gọi khi app còn hiển thị để giữ quyền camera). */
        fun startStandby(context: Context) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, HandPointerService::class.java).setAction(ACTION_ARM)
            )
        }

        fun stopStandby(context: Context) = stop(context)

        fun stop(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, HandPointerService::class.java).setAction(ACTION_STOP)
                )
            }
        }

        fun toggleTap(context: Context) {
            runCatching {
                context.startService(
                    Intent(context, HandPointerService::class.java).setAction(ACTION_TAP_TOGGLE)
                )
            }
        }
    }
}
