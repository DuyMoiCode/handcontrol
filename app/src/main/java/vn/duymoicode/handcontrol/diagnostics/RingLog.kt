package vn.duymoicode.handcontrol.diagnostics

import java.util.Locale

/** Một dòng nhật ký: thời điểm (ms, đồng hồ đơn điệu) + nhãn + nội dung. */
data class LogEntry(
    val atMs: Long,
    val tag: String,
    val text: String,
    val note: String = ""
) {
    fun format(): String {
        val totalSeconds = atMs / 1000
        val mm = totalSeconds / 60
        val ss = totalSeconds % 60
        val ms = atMs % 1000
        val time = String.format(Locale.US, "%02d:%02d.%03d", mm, ss, ms)
        return if (note.isEmpty()) "$time [$tag] $text" else "$time [$tag] $text · $note"
    }
}

/**
 * Nhật ký vòng, thuần Kotlin để test được: giữ tối đa [maxEntries] dòng, mới nhất ở đầu.
 *
 * Không dùng `SystemClock` ở đây — thời điểm do phía gọi truyền vào, nên unit test điều khiển
 * được thời gian.
 */
class RingLog(private val maxEntries: Int = 600) {

    private val items = ArrayDeque<LogEntry>()

    val size: Int get() = items.size

    fun add(entry: LogEntry) {
        items.addFirst(entry)
        while (items.size > maxEntries) items.removeLast()
    }

    /** Mới nhất trước. */
    fun snapshot(): List<LogEntry> = items.toList()

    fun clear() = items.clear()

    fun dump(): String = items.reversed().joinToString("\n") { it.format() }

    fun dumpNewestFirst(): String = items.joinToString("\n") { it.format() }
}
