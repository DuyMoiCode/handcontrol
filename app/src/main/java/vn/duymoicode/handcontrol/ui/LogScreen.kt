package vn.duymoicode.handcontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vn.duymoicode.handcontrol.diagnostics.LogEntry

/**
 * Tab **Nhật ký**: một thẻ chứa log (cuộn riêng bên trong) và một thẻ thông tin app ở dưới.
 *
 * Log cuộn trong thẻ chứ không cuộn cả trang: như vậy thẻ thông tin luôn nằm ngay dưới,
 * không bị đẩy xuống hàng nghìn dòng.
 */
@Composable
fun LogScreen(
    entries: List<LogEntry>,
    onExport: () -> Unit,
    onClear: () -> Unit,
    logEnabled: Boolean,
    onToggleLog: () -> Unit,
    appInfo: List<Pair<String, String>>
) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Section("Nhật ký chẩn đoán") {
            ButtonRow {
                ActionButton("Xuất / chia sẻ", primary = true, onClick = onExport)
                ActionButton("Xoá log", onClick = onClear)
            }
            ButtonRow(topPadding = 6) {
                ActionButton(
                    if (logEnabled) "Ghi log: BẬT" else "Ghi log: TẮT",
                    primary = logEnabled,
                    onClick = onToggleLog
                )
            }

            if (entries.isEmpty()) {
                Text(
                    if (logEnabled) "Chưa có dòng log nào."
                    else "Ghi log đang TẮT (mặc định). Bấm \"Ghi log: TẮT\" để bật khi cần chẩn đoán.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextDim,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                )
            } else {
                // Cao tối đa ~360dp rồi tự cuộn, để thẻ thông tin bên dưới vẫn thấy được.
                LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .padding(top = 8.dp)
                ) {
                    items(entries) { entry ->
                        Text(
                            text = entry.format(),
                            style = MaterialTheme.typography.labelSmall,
                            color = colorFor(entry),
                            lineHeight = 15.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Section("Thông tin") {
            appInfo.forEach { (label, value) ->
                InfoRow(label, value)
            }
        }
    }
}

private fun colorFor(entry: LogEntry): Color {
    val text = entry.text
    return when {
        text.contains("THẤT BẠI") || text.contains("BỊ HUỶ") || text.contains("NGỪNG") -> Bad
        text.contains("GẦN") || text.contains("thành công") || text.contains("hoàn tất") -> Good
        text.contains("XA") -> Warn
        else -> Color(0xFFD7E3EC)
    }
}
