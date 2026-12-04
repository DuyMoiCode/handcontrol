package vn.duymoicode.handcontrol.tracking

import android.content.Context
import android.os.SystemClock
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import vn.duymoicode.handcontrol.camera.FrameConverter
import vn.duymoicode.handcontrol.rust.RustBridge
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import kotlin.math.hypot

/** Một mẫu bàn tay: toạ độ **chuẩn hoá 0..1 trong ảnh**, tỉ lệ chạm ngón, hướng ảnh. */
data class HandSample(
    val x: Float,
    val y: Float,
    val pinchRatio: Float,
    /** Tỉ lệ chạm ngón cái ↔ ngón giữa (dùng để cuộn). */
    val middleRatio: Float,
    /** Tỉ lệ chạm ngón cái ↔ ngón áp út (dùng để "trở về"). */
    val ringRatio: Float = 1f,
    /** Tỉ lệ chạm ngón cái ↔ ngón út (dùng để "home"). */
    val pinkyRatio: Float = 1f,
    val rotationDegrees: Int,
    val atMs: Long,
    /** 21 khớp × (x, y) chuẩn hoá trong ảnh đã xoay thẳng — dùng để vẽ khung xương khi test cam. */
    val points: FloatArray = FloatArray(42),
    /** Cỡ ảnh đã đưa vào model (sau khi xoay) — cần để chiếu đúng kiểu FILL_CENTER. */
    val imageWidth: Int = 0,
    val imageHeight: Int = 0
)

/**
 * Bọc MediaPipe Hand Landmarker cho **một** bàn tay, chạy CPU, chế độ LIVE_STREAM.
 *
 * Vì sao CPU: ở HandTrack, GPU delegate trên máy này tốn ~48 ms/khung do upload texture, còn CPU
 * ~22 ms. Với con trỏ chỉ cần 15–20 FPS nên CPU ổn định hơn và không có rủi ro driver.
 */
class HandPointerEngine(
    private val context: Context,
    private val onSample: (HandSample) -> Unit,
    private val onLost: () -> Unit
) {

    private var landmarker: HandLandmarker? = null
    private val converter = FrameConverter()
    private var lastTimestamp = 0L
    private var lastHandAt = 0L
    private var lastImageWidth = 0
    private var lastImageHeight = 0

    /**
     * Graph MediaPipe còn dùng được không.
     *
     * `detectAsync` có thể lỗi "task graph hasn't been successfully started" nếu graph vừa bị đóng
     * và mở lại quá nhanh — khi đó phải dựng lại instance mới thay vì gửi khung tiếp.
     */
    val isReady: Boolean get() = landmarker != null && !broken

    @Volatile
    private var broken = false

    fun start(): Boolean {
        if (isReady) return true
        if (landmarker != null && broken) {
            // Graph cũ đã hỏng: đóng hẳn rồi dựng lại.
            DiagnosticLogger.log("TRACK", "graph lỗi → dựng lại model")
            runCatching { landmarker?.close() }
            landmarker = null
            broken = false
        }
        val built = runCatching {
            val base = BaseOptions.builder()
                .setModelAssetPath(MODEL_ASSET)
                .setDelegate(Delegate.CPU)
                .build()
            val options = HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setMinHandDetectionConfidence(0.4f)
                .setMinHandPresenceConfidence(0.4f)
                .setMinTrackingConfidence(0.4f)
                .setResultListener { result, _ -> handle(result) }
                .setErrorListener { error ->
                    val message = error.message ?: ""
                    if (message.contains("task graph", ignoreCase = true)) broken = true
                    DiagnosticLogger.log("TRACK", "lỗi MediaPipe", message)
                }
                .build()
            HandLandmarker.createFromOptions(context, options)
        }.getOrElse { error ->
            DiagnosticLogger.log(
                "TRACK",
                "KHÔNG NẠP ĐƯỢC MODEL",
                "${error.javaClass.simpleName}: ${error.message}"
            )
            null
        }
        landmarker = built
        if (built != null) DiagnosticLogger.log("TRACK", "model bàn tay đã nạp (CPU)")
        return built != null
    }

    /**
     * Đưa một khung camera vào model. Ảnh được xoay thẳng + thu nhỏ **một lần** bằng [FrameConverter]
     * (không cấp phát Bitmap mới mỗi khung).
     */
    fun submit(image: ImageProxy) {
        val instance = landmarker ?: return
        // QUAN TRỌNG: FrameConverter nhận cỡ đích theo hệ **trước khi xoay** rồi tự hoán đổi
        // (`outWidth = targetHeight` khi xoay 90/270). Vì vậy luôn truyền (480, 360):
        //  - xoay 0°   → ảnh ra 480×360 (ngang)
        //  - xoay 90/270 → ảnh ra 360×480 (dọc)
        // Bản trước truyền (360, 480) khi máy dọc nên ảnh ra lại 480×360 → nội dung bị thu nhỏ
        // và thêm vùng trống, làm toàn bộ toạ độ landmark lệch khỏi tay.
        val targetWidth = 480
        val targetHeight = 360
        val bitmap = runCatching { converter.convert(image, targetWidth, targetHeight) }.getOrNull()
            ?: return
        lastImageWidth = bitmap.width
        lastImageHeight = bitmap.height
        val timestamp = SystemClock.uptimeMillis()
        // MediaPipe yêu cầu timestamp tăng dần tuyệt đối.
        if (timestamp <= lastTimestamp) return
        lastTimestamp = timestamp
        runCatching {
            instance.detectAsync(BitmapImageBuilder(bitmap).build(), timestamp)
        }.onFailure { error ->
            DiagnosticLogger.log("TRACK", "detectAsync lỗi", error.message ?: "")
        }
    }

    fun stop() {
        runCatching { landmarker?.close() }
        landmarker = null
        runCatching { converter.release() }
    }

    private fun handle(result: HandLandmarkerResult) {
        val landmarks = result.landmarks().firstOrNull()
        if (landmarks == null || landmarks.size < 21) {
            // Không thấy tay: chỉ báo mất tay nếu đã từng thấy.
            if (lastHandAt > 0 && SystemClock.uptimeMillis() - lastHandAt > LOST_MS) onLost()
            return
        }
        val points = FloatArray(42)
        for (i in 0 until minOf(21, landmarks.size)) {
            points[i * 2] = landmarks[i].x()
            points[i * 2 + 1] = landmarks[i].y()
        }

        // Toán landmark chạy bằng Rust; nếu không có .so thì tính bằng Kotlin như cũ.
        var midX: Float
        var midY: Float
        var ratio: Float
        var middleRatio: Float
        var ringRatio: Float
        var pinkyRatio: Float
        val rust = FloatArray(6)
        if (RustBridge.pointer(points, rust)) {
            midX = rust[0]
            midY = rust[1]
            ratio = rust[2]
            middleRatio = rust[3]
            ringRatio = rust[4]
            pinkyRatio = rust[5]
        } else {
            val palm = hypot(landmarks[5].x() - landmarks[17].x(), landmarks[5].y() - landmarks[17].y())
            val safePalm = if (palm > 0.0001f) palm else 1f
            midX = (landmarks[4].x() + landmarks[12].x() + landmarks[20].x()) / 3f
            midY = (landmarks[4].y() + landmarks[12].y() + landmarks[20].y()) / 3f
            ratio = if (palm > 0.0001f) hypot(landmarks[4].x() - landmarks[8].x(), landmarks[4].y() - landmarks[8].y()) / safePalm else 1f
            middleRatio = if (palm > 0.0001f) hypot(landmarks[4].x() - landmarks[12].x(), landmarks[4].y() - landmarks[12].y()) / safePalm else 1f
            ringRatio = if (palm > 0.0001f) hypot(landmarks[4].x() - landmarks[16].x(), landmarks[4].y() - landmarks[16].y()) / safePalm else 1f
            pinkyRatio = if (palm > 0.0001f) hypot(landmarks[4].x() - landmarks[20].x(), landmarks[4].y() - landmarks[20].y()) / safePalm else 1f
        }

        lastHandAt = SystemClock.uptimeMillis()
        onSample(
            HandSample(
                x = midX,
                y = midY,
                pinchRatio = ratio,
                middleRatio = middleRatio,
                ringRatio = ringRatio,
                pinkyRatio = pinkyRatio,
                rotationDegrees = 0,
                atMs = lastHandAt,
                points = points,
                imageWidth = lastImageWidth,
                imageHeight = lastImageHeight
            )
        )
        // Dọn bộ đệm ảnh dùng lại khi mất tay lâu (giải phóng bộ nhớ).
        if (lastHandAt > 0 && SystemClock.uptimeMillis() - lastHandAt > LOST_MS * 4) {
            converter.release()
        }
    }

    private companion object {
        const val MODEL_ASSET = "hand_landmarker.task"
        const val LOST_MS = 350L
    }
}
