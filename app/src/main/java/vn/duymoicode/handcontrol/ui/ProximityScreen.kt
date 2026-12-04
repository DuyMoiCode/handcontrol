package vn.duymoicode.handcontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import vn.duymoicode.handcontrol.data.ProximitySnapshot
import java.util.Locale

/**
 * Màn hình cảm biến đánh thức — Phase 0.1.
 *
 * Một thẻ duy nhất: thông tin phần cứng ở trên, số đo trực tiếp ở dưới. Gộp lại để không phải
 * cuộn hai khối cho cùng một cảm biến, và để các dòng "Tên · Hãng", "Dải · Phân giải",
 * "Nguồn · Kiểu" nằm chung hàng thay vì mỗi thứ một dòng.
 */
@Composable
fun ProximityScreen(
    snapshot: ProximitySnapshot,
    onStartTest: () -> Unit = {},
    onStopTest: () -> Unit = {}
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Section("Cảm biến") {
            if (!snapshot.available) {
                Text(
                    "Máy không khai báo cảm biến tiệm cận (hoặc bị ROM ẩn). Không dùng được để kích hoạt.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Bad
                )
            }

            // Thông tin phần cứng — gộp 2 mục/hàng.
            InfoRow("Tên · Hãng", "${snapshot.name.orDash()} · ${snapshot.vendor.orDash()}", mono = true)
            InfoRow(
                "Dải · Phân giải",
                "${fmt(snapshot.maxRangeCm)} cm · ${fmt(snapshot.resolutionCm)} cm"
            )
            InfoRow(
                "Nguồn · Kiểu",
                "${fmt(snapshot.powerMa)} mA · " +
                    if (snapshot.binary) "nhị phân" else "đo khoảng cách",
                color = if (snapshot.binary) Warn else Good
            )

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Badge(
                    if (snapshot.monitoring) "ĐANG ĐO" else "CHƯA ĐO",
                    if (snapshot.monitoring) Good else TextDim
                )
                Hint(
                    if (snapshot.monitoring) "Đưa tay lại gần / ra xa để xem số nhảy."
                    else "Bấm \"Bắt đầu đo\" rồi che cảm biến."
                )
            }

            // Số đo trực tiếp — gộp khoảng cách + trạng thái thành 1 hàng.
            InfoRow(
                "Khoảng cách",
                if (snapshot.distanceCm == null) "—"
                else "${fmt(snapshot.distanceCm)} cm · ${if (snapshot.near) "GẦN" else "XA"}",
                color = when {
                    snapshot.distanceCm == null -> TextDim
                    snapshot.near -> Warn
                    else -> Good
                }
            )
            InfoRow(
                "Sự kiện · nền · màn tắt",
                "${snapshot.eventsTotal} · ${snapshot.eventsWhileBackground} · " +
                    snapshot.eventsWhileScreenOff,
                color = if (snapshot.eventsWhileBackground > 0 || snapshot.eventsWhileScreenOff > 0)
                    Good else TextDim
            )
            InfoRow("Lần cuối", lastEventText(snapshot.lastEventAtMs))
            if (snapshot.lastEventNote.isNotEmpty()) {
                InfoRow("Ghi chú", snapshot.lastEventNote)
            }

            Gap(8)
            ActionRow({
                if (snapshot.monitoring) {
                    ActionButton("Dừng đo", onClick = onStopTest)
                } else {
                    ActionButton("Bắt đầu đo", primary = true, onClick = onStartTest)
                }
            })
            Hint(
                "Số ở giữa là sự kiện khi app ở nền, số sau là khi màn hình tắt. " +
                    "Nếu vẫn tăng khi tắt màn hình thì cảm biến dùng được để đánh thức.",
                color = TextDim
            )
        }
    }
}

/** Tên/hãng rỗng thì hiện "—" thay vì chuỗi trắng. */
private fun String?.orDash(): String = if (this.isNullOrBlank()) "—" else this

/** Thời gian kể từ sự kiện cuối, dạng "vừa xong" / "12 s trước" / "3 phút trước". */
internal fun lastEventText(atMs: Long): String {
    if (atMs <= 0L) return "—"
    val delta = System.currentTimeMillis() - atMs
    if (delta < 0L) return "vừa xong"
    val seconds = delta / 1000L
    return when {
        seconds < 2L -> "vừa xong"
        seconds < 60L -> "$seconds s trước"
        seconds < 3600L -> "${seconds / 60L} phút trước"
        else -> "${seconds / 3600L} giờ trước"
    }
}

internal fun fmt(value: Float): String = String.format(Locale.US, "%.1f", value)
