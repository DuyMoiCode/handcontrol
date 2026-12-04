package vn.duymoicode.handcontrol.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import vn.duymoicode.handcontrol.diagnostics.LogEntry

/** Nhật ký chẩn đoán: mới nhất ở trên, màu theo mức độ. */
@Composable
fun LogScreen(
    entries: List<LogEntry>,
    onExport: () -> Unit,
    onClear: () -> Unit,
    logEnabled: Boolean,
    onToggleLog: () -> Unit
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ActionButton("Xuất / chia sẻ", primary = true, onClick = onExport)
            ActionButton("Xoá log", onClick = onClear)
            ActionButton(if (logEnabled) "Ghi log: BẬT" else "Ghi log: TẮT", primary = logEnabled, onClick = onToggleLog)
        }
        if (entries.isEmpty()) {
            Text(
                if (logEnabled) "Chưa có dòng log nào." else "Ghi log đang TẮT (mặc định). Bấm \"Ghi log: TẮT\" để bật khi cần chẩn đoán.",
                style = MaterialTheme.typography.bodySmall,
                color = TextDim,
                modifier = Modifier.padding(16.dp)
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxWidth()) {
            items(entries) { entry ->
                Text(
                    text = entry.format(),
                    style = MaterialTheme.typography.labelSmall,
                    color = colorFor(entry),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 2.dp)
                )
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
