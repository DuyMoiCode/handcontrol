package vn.duymoicode.handcontrol.camera

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import vn.duymoicode.handcontrol.data.CameraSnapshot
import vn.duymoicode.handcontrol.data.Phase0State
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import java.util.concurrent.Executors

/**
 * LifecycleOwner tối giản cho service: CameraX cần một lifecycle để tự quản lý mở/đóng camera.
 * Service không phải Activity nên phải tự tạo — và phải đặt trạng thái DESTROYED khi dừng để
 * CameraX giải phóng camera thật sự.
 */
class ServiceLifecycleOwner : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry

    fun start() {
        runCatching {
            // Instance luôn mới khi mở camera nên chỉ có đường INITIALIZED → STARTED.
            registry.currentState = Lifecycle.State.STARTED
        }
    }

    /**
     * Đặt DESTROYED để CameraX nhả camera.
     *
     * Chỉ hợp lệ khi lifecycle đã ít nhất CREATED — gọi `stop()` trên owner **chưa từng start**
     * ném `IllegalStateException: State must be at least CREATED to move to DESTROYED` và làm chết
     * app (đúng lỗi gặp khi tắt chế độ chờ lúc camera chưa mở).
     */
    fun stop() {
        runCatching {
            val current = registry.currentState
            if (current != Lifecycle.State.INITIALIZED && current != Lifecycle.State.DESTROYED) {
                registry.currentState = Lifecycle.State.DESTROYED
            }
        }
    }
}

/**
 * Prototype Phase 0: mở camera trước, đếm khung hình, đo FPS và **đếm số khung khi ứng dụng ở nền**.
 *
 * Chưa chạy AI ở bước này — mục tiêu duy nhất là trả lời câu hỏi "camera foreground service có
 * tiếp tục nhận khung khi ứng dụng bị đẩy xuống nền không?".
 */
class CameraController(private val context: Context) {

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "handcontrol-analysis").apply { priority = Thread.NORM_PRIORITY }
    }
    private val owner = ServiceLifecycleOwner()

    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null

    private var frames = 0L
    private var backgroundFrames = 0L
    private var lastFrameAt = 0L
    private val recent = ArrayDeque<Long>()

    @Volatile
    private var running = false

    fun start() {
        if (running) return
        running = true
        DiagnosticLogger.log("CAM", "đang mở camera trước…")

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val cameraProvider = future.get()
                provider = cameraProvider
                cameraProvider.unbindAll()

                val selector = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(1280, 720),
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

                owner.start()
                val camera = cameraProvider.bindToLifecycle(
                    owner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    useCase
                )
                val info = camera.cameraInfo
                Phase0State.updateCamera { current ->
                    current.copy(
                        running = true,
                        error = null,
                        lens = if (info.lensFacing == CameraSelector.LENS_FACING_FRONT) "trước" else "sau",
                        rotationDegrees = info.sensorRotationDegrees
                    )
                }
                DiagnosticLogger.log(
                    "CAM",
                    "camera đã mở",
                    "sensorRotation=${info.sensorRotationDegrees}° · " +
                        "SDK=${Build.VERSION.SDK_INT}"
                )
            }.onFailure { error ->
                running = false
                val message = "${error.javaClass.simpleName}: ${error.message ?: ""}".take(180)
                Phase0State.updateCamera { it.copy(running = false, error = message) }
                DiagnosticLogger.log("CAM", "MỞ CAMERA THẤT BẠI", message)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        if (!running && analysis == null) return
        running = false
        runCatching { analysis?.clearAnalyzer() }
        runCatching { provider?.unbindAll() }
        owner.stop()
        analysis = null
        executor.shutdown()
        Phase0State.resetCamera()
        DiagnosticLogger.log("CAM", "đã đóng camera")
    }

    /** Gọi định kỳ để phát hiện khung hình ngừng về (màn hình tắt, bị app khác chiếm camera…). */
    fun checkStall(nowMs: Long = SystemClock.uptimeMillis()) {
        if (!running) return
        val last = lastFrameAt
        if (last == 0L) return
        val gap = nowMs - last
        Phase0State.updateCamera { it.copy(frameStallMs = gap) }
        if (gap > STALL_MS && gap - STALL_MS < TICK_MS + 50) {
            DiagnosticLogger.log(
                "CAM",
                "KHUNG HÌNH NGỪNG VỀ",
                "im ${gap / 1000} s · app ${if (Phase0State.appForeground) "hiển thị" else "ở nền"}"
            )
        }
    }

    private fun onFrame(image: ImageProxy) {
        try {
            val now = SystemClock.uptimeMillis()
            frames++
            if (!Phase0State.appForeground) backgroundFrames++
            lastFrameAt = now
            recent.addLast(now)
            while (recent.isNotEmpty() && now - recent.first() > 1_000L) recent.removeFirst()
            val fps = recent.size.toFloat()
            val width = image.width
            val height = image.height
            val rotation = image.imageInfo.rotationDegrees
            Phase0State.updateCamera { current ->
                current.copy(
                    running = true,
                    frames = frames,
                    fps = fps,
                    lastFrameAtMs = now,
                    width = width,
                    height = height,
                    rotationDegrees = rotation,
                    backgroundFrames = backgroundFrames,
                    frameStallMs = 0L
                )
            }
        } finally {
            // Bắt buộc: không close thì pipeline chỉ nhận được đúng một khung.
            image.close()
        }
    }

    private companion object {
        const val STALL_MS = 2_000L
        const val TICK_MS = 1_000L
    }
}
