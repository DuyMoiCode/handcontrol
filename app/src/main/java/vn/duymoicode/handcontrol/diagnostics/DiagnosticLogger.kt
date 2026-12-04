package vn.duymoicode.handcontrol.diagnostics

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Nhật ký chẩn đoán dùng chung: service, camera, cảm biến và UI đều ghi vào đây.
 *
 * UI đọc qua [entries] (StateFlow) nên không cần callback thủ công.
 */
object DiagnosticLogger {

    private const val PREFS = "handcontrol.diag"
    private const val KEY_ENABLED = "logEnabled"

    /**
     * Ghi log bật/tắt. **Mặc định TẮT** để không tốn CPU/pin và không làm rối nhật ký khi dùng
     * bình thường; bật khi cần chẩn đoán.
     */
    @Volatile
    var enabled: Boolean = false
        private set

    fun init(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        enabled = prefs.getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, value: Boolean) {
        enabled = value
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, value).apply()
        if (!value) clear()
    }

    private val log = RingLog(maxEntries = 600)

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries

    fun log(tag: String, text: String, note: String = "") {
        if (!enabled) return
        log.add(LogEntry(SystemClock.uptimeMillis(), tag, text, note))
        _entries.value = log.snapshot()
    }

    fun clear() {
        log.clear()
        _entries.value = emptyList()
    }

    fun dump(): String = log.dump()

    fun dumpNewestFirst(): String = log.dumpNewestFirst()
}
