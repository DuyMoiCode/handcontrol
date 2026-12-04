package vn.duymoicode.handcontrol

import android.app.Application
import android.os.SystemClock
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import java.io.File

/**
 * Bắt lỗi không xử lý được để **không mất dấu vết khi app bị crash**.
 *
 * Trước đây service chết là mất luôn nhật ký (chỉ nằm trong RAM), nên không biết crash ở đâu.
 * Giờ stack trace được ghi ra `filesDir/last-crash.txt`, và lần mở app sau nó được nạp vào
 * nhật ký với nhãn `CRASH` để xem/gửi đi được.
 */
class HandControlApp : Application() {

    override fun onCreate() {
        super.onCreate()
        DiagnosticLogger.init(this)
        installCrashHandler()
        reportPreviousCrash()
    }

    private fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = buildString {
                    appendLine("lúc=${SystemClock.elapsedRealtime()}ms thread=${thread.name}")
                    appendLine(error.javaClass.name + ": " + error.message)
                    error.stackTrace.take(25).forEach { appendLine("  at $it") }
                    error.cause?.let { cause ->
                        appendLine("cause: ${cause.javaClass.name}: ${cause.message}")
                        cause.stackTrace.take(10).forEach { appendLine("  at $it") }
                    }
                }
                File(filesDir, CRASH_FILE).writeText(trace)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun reportPreviousCrash() {
        runCatching {
            val file = File(filesDir, CRASH_FILE)
            if (!file.exists()) return
            val text = file.readText().take(4000)
            file.delete()
            val lines = text.lines().filter { it.isNotBlank() }
            DiagnosticLogger.log(
                "CRASH",
                "lần chạy trước bị dừng đột ngột",
                lines.firstOrNull().orEmpty()
            )
            lines.drop(1).take(12).forEach { line ->
                DiagnosticLogger.log("CRASH", line.trim().take(180))
            }
        }
    }

    private companion object {
        const val CRASH_FILE = "last-crash.txt"
    }
}
