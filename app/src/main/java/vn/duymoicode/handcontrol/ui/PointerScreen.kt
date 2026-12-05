package vn.duymoicode.handcontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.duymoicode.handcontrol.data.PointerSnapshot

/**
 * Tab **Con trỏ**: bật/tắt con trỏ tay và xem trạng thái thật.
 *
 * Con trỏ cần 3 thứ: quyền camera (có hình), quyền hiển thị trên ứng dụng khác (để vẽ), và dịch vụ
 * trợ năng (chỉ cần khi muốn "chạm = bấm"). Thiếu cái nào app nói rõ cái đó.
 */
@Composable
fun PointerScreen(
    snapshot: PointerSnapshot,
    gain: Float,
    pinchEnter: Float,
    dragGain: Float,
    touchEnabled: Boolean,
    onGainDown: () -> Unit,
    onGainUp: () -> Unit,
    onDragGainDown: () -> Unit,
    onDragGainUp: () -> Unit,
    onPinchDown: () -> Unit,
    onPinchUp: () -> Unit,
    hasCamera: Boolean,
    overlayGranted: Boolean,
    a11yEnabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onOpenOverlaySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onToggleTap: () -> Unit,
    gate: String,
    gateOn: Boolean,
    onToggleGate: () -> Unit,
    notifGranted: Boolean,
    onBatteryOpt: () -> Unit,
    onAutostart: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Section("Điều kiện") {
            InfoRow(
                "Quyền camera",
                if (hasCamera) "đã cấp" else "THIẾU",
                color = if (hasCamera) Good else Bad
            )
            InfoRow(
                "Hiển thị trên ứng dụng khác",
                if (overlayGranted) "đã cấp" else "THIẾU (bắt buộc để vẽ con trỏ)",
                color = if (overlayGranted) Good else Bad
            )
            InfoRow(
                "Dịch vụ trợ năng",
                if (a11yEnabled) "đã bật" else "chưa bật (chỉ cần khi muốn chạm = bấm)",
                color = if (a11yEnabled) Good else Warn
            )
            if (!overlayGranted) {
                ButtonRow(topPadding = 6) {
                    ActionButton("Cấp quyền hiển thị", primary = true, onClick = onOpenOverlaySettings)
                }
            }
            if (!a11yEnabled) {
                ButtonRow(topPadding = 6) {
                    ActionButton("Mở Cài đặt trợ năng", onClick = onOpenAccessibilitySettings)
                }
            }
        }

        Section("Độ nhạy con trỏ") {
            InfoRow("Độ nhạy", fmt2(gain) + "×", color = Cyan, mono = true)
            ButtonRow {
                ActionButton("−", onClick = onGainDown)
                ActionButton("+", onClick = onGainUp)
                ActionButton(
                    if (touchEnabled) "Điều khiển bằng ngón: BẬT" else "Điều khiển bằng ngón: TẮT",
                    onClick = onToggleTap
                )
            }
            Text(
                "1× = phải di tay 75% khung mới hết màn hình. 2× = nhạy gấp đôi (đi hết màn hình " +
                    "với nửa quãng đường). 0,5× = phải vung tay rộng.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Section("Tốc độ kéo / cuộn (ngón giữa)") {
            InfoRow(
                "Hệ số kéo",
                fmt1(dragGain) + "×",
                color = Cyan,
                mono = true
            )
            ButtonRow {
                ActionButton("−", onClick = onDragGainDown)
                ActionButton("+", onClick = onDragGainUp)
            }
            Text(
                "1× = nội dung đi đúng quãng tay. 1,6× = đi 1,6 lần (cuộn xa hơn với cùng quãng tay). " +
                    "Thấy chậm thì tăng, thấy trượt quá thì giảm.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Section("Ngưỡng chạm ngón (áp cho cả hai ngón)") {
            InfoRow(
                "Ngưỡng vào",
                fmt2(pinchEnter),
                color = Cyan,
                mono = true
            )
            InfoRow(
                "Tỉ lệ đo được",
                fmt2(snapshot.pinchRatio),
                color = if (snapshot.pinchRatio <= pinchEnter) Good else TextDim,
                mono = true
            )
            ButtonRow {
                ActionButton("−", onClick = onPinchDown)
                ActionButton("+", onClick = onPinchUp)
            }
            Text(
                "Chạm oan → bấm −. Ngưỡng nên thấp hơn “Tỉ lệ đo được” khoảng 0,10.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Section("Bật bằng cảm biến tiệm cận") {
            InfoRow(
                "Trạng thái",
                when {
                    !gateOn -> "tắt"
                    else -> gate
                },
                color = when {
                    !gateOn -> TextDim
                    gate.contains("kích hoạt", true) -> Good
                    gate.contains("kiểm tra", true) -> Warn
                    else -> Cyan
                }
            )
            InfoRow(
                "Trợ năng (cần để bấm)",
                if (a11yEnabled) "đã bật" else "CHƯA BẬT",
                color = if (a11yEnabled) Good else Bad
            )
            ButtonRow {
                ActionButton(
                    if (gateOn) "Tắt chế độ chờ" else "Bật chế độ chờ",
                    // Loại trừ với con trỏ thủ công: đang bật con trỏ thì không bật chờ.
                    enabled = gateOn || !snapshot.active,
                    onClick = onToggleGate
                )
            }
            if (gateOn) {
                Text(
                    "Đang chạy nền — cần 3 quyền:",
                    style = MaterialTheme.typography.labelMedium,
                    color = Cyan,
                    modifier = Modifier.padding(top = 6.dp)
                )
                InfoRow("1. Thông báo", if (notifGranted) "đã cấp" else "CHƯA CẤP",
                    color = if (notifGranted) Good else Bad)
                InfoRow("2. Miễn tối ưu pin", "chạm nút bên dưới", color = TextDim)
                InfoRow("3. Tự khởi động (HyperOS)", "chạm nút bên dưới", color = TextDim)
                ButtonRow {
                    ActionButton("Miễn tối ưu pin", onClick = onBatteryOpt)
                    ActionButton("Tự khởi động", onClick = onAutostart)
                }
            }

            Text(
                "Camera tắt khi chờ. Đưa tay tới cảm biến → kiểm tra 5 giây: thấy tay xoè thì bật " +
                    "con trỏ và báo; không thấy thì tắt camera, chờ tiếp.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Section("Con trỏ") {
            InfoRow("Đang chạy", if (snapshot.active) "CÓ" else "KHÔNG", color = if (snapshot.active) Good else TextDim)
            InfoRow("Thấy tay", if (snapshot.handSeen) "có" else "không", color = if (snapshot.handSeen) Good else TextDim)
            InfoRow("FPS xử lý", fmt0(snapshot.fps), color = Cyan)
            InfoRow("Trạng thái ngón", snapshot.pinch, color = when (snapshot.pinch) {
                "PRESSED" -> Good
                "CANDIDATE" -> Warn
                else -> TextDim
            })
            InfoRow("Tỉ lệ chạm", fmt2(snapshot.pinchRatio), mono = true)
            InfoRow("Vị trí", "${snapshot.x.toInt()} , ${snapshot.y.toInt()}", mono = true)
            InfoRow("Số lần bấm", snapshot.taps.toString(), mono = true)
            snapshot.error?.let {
                Text("Lỗi: $it", style = MaterialTheme.typography.bodySmall, color = Bad)
            }
            ButtonRow(topPadding = 6) {
                ActionButton(
                    "Bật con trỏ",
                    // Loại trừ với chế độ chờ: đang chờ thì không bật thủ công.
                    enabled = !snapshot.active && !gateOn && hasCamera && overlayGranted,
                    primary = true,
                    onClick = onStart
                )
                ActionButton("Tắt", enabled = snapshot.active, onClick = onStop)
            }
        }

        Section("Cách dùng") {
            Text(
                "1. Bật con trỏ → điểm cyan đi theo tâm bàn tay (trung điểm ngón cái, giữa, út).\n" +
                    "2. Chạm ngón cái vào đầu ngón để ra lệnh:\n" +
                    "   • trỏ = nhấn (cyan) · giữa = giữ/kéo (cam)\n" +
                    "   • áp út = trở về (tím) · út = home (xanh lá)\n" +
                    "3. Bỏ tay: con trỏ ẩn sau ~0,35 s, mọi lần giữ được nhả.\n" +
                    "An toàn: giữ quá 5 s, đứng hình 0,45 s hoặc im 2,5 s → tự nhả chạm.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                lineHeight = 17.sp
            )
        }
    }
}
