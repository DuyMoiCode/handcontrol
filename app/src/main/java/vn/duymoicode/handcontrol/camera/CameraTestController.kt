package vn.duymoicode.handcontrol.camera

import android.content.Context
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.MirrorMode
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.tracking.HandPointerEngine
import vn.duymoicode.handcontrol.tracking.HandSample
import java.util.concurrent.Executors

/**
 * Buổi **test camera**: vừa hiện hình preview vừa chạy model để thấy tay mình và 21 khớp.
 *
 * Chỉ dùng khi con trỏ đang tắt — camera chỉ cho một ứng dụng/instance dùng tại một thời điểm.
 * Ảnh đưa vào model được thu nhỏ 360×480 (hoặc 480×360) nên vẫn nhẹ, còn preview là luồng riêng
 * của CameraX nên không tốn thêm lần chuyển đổi nào.
 */
class CameraTestController(
    private val context: Context,
    private val lifecycleOwner: LifecycleOwner,
    private val onSample: (HandSample) -> Unit,
    private val onLost: () -> Unit,
    private val onFps: (Float) -> Unit,
    private val onError: (String) -> Unit
) {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "handcontrol-testcam").apply { priority = Thread.NORM_PRIORITY }
    }
    private val engine = HandPointerEngine(context, onSample = onSample, onLost = onLost)
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var frames = 0L
    private var lastFpsAt = 0L
    var isRunning = false
        private set

    fun start(previewView: PreviewView) {
        if (isRunning) return
        if (!engine.start()) {
            onError("không nạp được model bàn tay")
            return
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val cameraProvider = future.get()
                provider = cameraProvider
                cameraProvider.unbindAll()

                // Tắt lật gương tự động của CameraX: hướng hiển thị do app quyết định (cờ "Gương"),
                // nhờ vậy preview và khung xương luôn dùng chung một phép biến đổi.
                val preview = Preview.Builder()
                    .setMirrorMode(MirrorMode.MIRROR_MODE_OFF)
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }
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
                cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    preview,
                    useCase
                )
                isRunning = true
                DiagnosticLogger.log("TESTCAM", "đã mở preview + model")
            }.onFailure { error ->
                val message = "${error.javaClass.simpleName}: ${error.message}".take(160)
                isRunning = false
                onError(message)
                DiagnosticLogger.log("TESTCAM", "KHÔNG MỞ ĐƯỢC CAMERA", message)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun stop() {
        isRunning = false
        runCatching { analysis?.clearAnalyzer() }
        runCatching { provider?.unbindAll() }
        analysis = null
        runCatching { engine.stop() }
        executor.shutdown()
        DiagnosticLogger.log("TESTCAM", "đã đóng test camera")
    }

    private fun onFrame(image: ImageProxy) {
        try {
            val now = SystemClock.uptimeMillis()
            frames++
            if (lastFpsAt == 0L) lastFpsAt = now
            if (now - lastFpsAt >= 1_000L) {
                onFps(frames * 1000f / (now - lastFpsAt))
                frames = 0
                lastFpsAt = now
            }
            engine.submit(image)
        } finally {
            image.close()
        }
    }
}
