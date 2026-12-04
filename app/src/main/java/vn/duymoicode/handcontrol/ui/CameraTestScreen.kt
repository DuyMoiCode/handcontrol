package vn.duymoicode.handcontrol.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import android.os.Handler
import android.os.Looper
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.duymoicode.handcontrol.camera.CameraTestController
import vn.duymoicode.handcontrol.overlay.HandLandmarksView
import java.util.Locale

/**
 * Tab **Test cam**: preview camera trước + khung xương 21 khớp vẽ đè, kèm số đo.
 *
 * Đây là màn hình để trả lời "model có thấy tay mình không" mà không cần app khác:
 * thấy khung xương = model đang thấy; không thấy gì = ánh sáng/khoảng cách/tư thế tay.
 */
@Composable
fun CameraTestScreen(
    hasCamera: Boolean,
    pointerActive: Boolean,
    transform: vn.duymoicode.handcontrol.interaction.PreviewTransform,
    skeletonMirror: Boolean,
    onRequestPermission: () -> Unit,
    onStopPointer: () -> Unit,
    onToggleMirror: () -> Unit,
    onToggleSkeleton: () -> Unit,
    onToggleRotate: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var running by remember { mutableStateOf(false) }
    var fps by remember { mutableFloatStateOf(0f) }
    var handSeen by remember { mutableStateOf(false) }
    var pinch by remember { mutableFloatStateOf(1f) }
    var error by remember { mutableStateOf<String?>(null) }
    var landmarks by remember { mutableStateOf<HandLandmarksView?>(null) }
    var rawX by remember { mutableFloatStateOf(0f) }
    var mappedX by remember { mutableFloatStateOf(0f) }

    val main = remember { Handler(Looper.getMainLooper()) }
    val controller = remember {
        CameraTestController(
            context = context,
            lifecycleOwner = lifecycleOwner,
            // Callback của MediaPipe chạy ở luồng khác → đẩy sang UI thread mới đụng View/state.
            onSample = { sample ->
                main.post {
                    handSeen = true
                    pinch = sample.pinchRatio
                    rawX = sample.x
                    mappedX = transform.mapLandmark(sample.x, sample.y).first
                    landmarks?.setFrameSize(sample.imageWidth, sample.imageHeight)
                    landmarks?.update(sample.points, sample.pinchRatio)
                }
            },
            onLost = {
                main.post {
                    handSeen = false
                    landmarks?.update(null, 1f)
                }
            },
            onFps = { value -> main.post { fps = value } },
            onError = { message -> main.post { error = message } }
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            if (running) controller.stop()
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!hasCamera) {
            Section("Quyền camera") {
                Text(
                    "Cần quyền camera để xem tay.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Bad
                )
                Row(Modifier.padding(top = 6.dp)) {
                    ActionButton("Cấp quyền camera", primary = true, onClick = onRequestPermission)
                }
            }
            return@Column
        }

        if (pointerActive) {
            Section("Con trỏ đang bật") {
                Text(
                    "Camera đang bị con trỏ dùng. Tắt con trỏ trước khi test cam (mỗi lúc chỉ một " +
                        "thành phần được mở camera).",
                    style = MaterialTheme.typography.bodySmall,
                    color = Warn
                )
                Row(Modifier.padding(top = 6.dp)) {
                    ActionButton("Tắt con trỏ", primary = true, onClick = onStopPointer)
                }
            }
            return@Column
        }

        // Khung hình preview 3:4 + lớp vẽ khung xương đè lên.
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF0A1218))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f),
                factory = { ctx ->
                    PreviewView(ctx).apply {
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                    }
                },
                update = { previewView ->
                    // Hướng hiển thị lấy từ cùng một cờ với khung xương (PreviewTransform).
                    previewView.scaleX = transform.scaleX
                    previewView.scaleY = transform.scaleY
                    if (!running) {
                        controller.start(previewView)
                        running = true
                    }
                }
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f),
                update = { view -> view.setTransform(transform) },
                factory = { ctx ->
                    HandLandmarksView(ctx).also {
                        it.setTransform(transform)
                        landmarks = it
                    }
                }
            )
            Row(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Badge(if (handSeen) "THẤY TAY" else "KHÔNG THẤY TAY", if (handSeen) Good else Bad)
                Badge(String.format(Locale.US, "%.0f FPS", fps), Cyan)
            }
        }

        Section("Hướng khung hình") {
            InfoRow("Gương hình", if (transform.previewMirror) "bật" else "tắt", color = if (transform.previewMirror) Cyan else TextDim)
            InfoRow("Lật khung xương", if (skeletonMirror) "bật" else "tắt", color = if (skeletonMirror) Cyan else TextDim)
            InfoRow("Quay 180°", if (transform.rotate180) "bật" else "tắt", color = if (transform.rotate180) Cyan else TextDim)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton("Đổi Gương hình", onClick = onToggleMirror)
                ActionButton("Đổi Lật xương", primary = true, onClick = onToggleSkeleton)
            }
            Row(Modifier.padding(top = 6.dp)) {
                ActionButton("Đổi Quay 180°", onClick = onToggleRotate)
            }
            Text(
                "Lật khung xương: bấm cho tới khi xương nằm đúng trên tay. Hình lộn ngược → " +
                    "Quay 180°. Gương hình chỉ đổi chiều hình, không ảnh hưởng xương.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Section("Số đo") {
            InfoRow("Thấy tay", if (handSeen) "có" else "không", color = if (handSeen) Good else Bad)
            InfoRow("FPS model", String.format(Locale.US, "%.0f", fps), color = Cyan)
            InfoRow(
                "Tỉ lệ chạm ngón",
                String.format(Locale.US, "%.2f", pinch),
                color = if (pinch <= 0.45f) Good else TextDim,
                mono = true
            )
            InfoRow("Đang chạy", if (running) "có" else "không", mono = true)
            // Số đo thô để đối chiếu: x thô của đầu ngón trỏ và x sau khi map (0..1).
            InfoRow("x thô → x vẽ", String.format(Locale.US, "%.2f → %.2f", rawX, mappedX), mono = true)
            error?.let { Text("Lỗi: $it", style = MaterialTheme.typography.bodySmall, color = Bad) }
            Row(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionButton(
                    "Dừng test",
                    enabled = running,
                    onClick = {
                        controller.stop()
                        running = false
                        handSeen = false
                        landmarks?.update(null, 1f)
                    }
                )
                ActionButton(
                    "Chạy lại",
                    enabled = !running,
                    primary = true,
                    onClick = { error = null }
                )
            }
        }

        Section("Đọc kết quả") {
            Text(
                "• Thấy khung xương trắng–cyan: model đang thấy tay, tư thế và ánh sáng ổn.\n" +
                    "• Không thấy gì: đưa tay cách camera 30–60 cm, lòng bàn tay hướng về camera, " +
                    "đủ sáng, đừng để tay sát mép khung.\n" +
                    "• Vòng quanh đầu ngón trỏ chuyển xanh lá khi chạm ngón cái — đó là ngưỡng " +
                    "con trỏ dùng để nhấn.\n" +
                    "• FPS < 10 mà máy nóng: giảm độ phân giải hoặc tắt bớt ứng dụng khác.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                lineHeight = 17.sp
            )
        }
    }
}
