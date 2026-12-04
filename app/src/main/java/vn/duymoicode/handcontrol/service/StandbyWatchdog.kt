package vn.duymoicode.handcontrol.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.settings.PointerSettings

/**
 * Giữ chế độ chờ cảm biến **sống qua việc bị kill**.
 *
 * Cơ chế (theo thứ tự hiệu lực):
 * 1. Foreground service `START_STICKY` + thông báo **thường trực** → hệ thống ít giết, và nếu giết
 *    thì tự dựng lại service (kèm cờ "đang chờ" đã lưu).
 * 2. `onTaskRemoved` → không dừng service khi người dùng vuốt app khỏi danh sách gần đây.
 * 3. **Alarm 15 phút**: nếu cờ chạy nền bật mà service không chạy → bật lại. Đây là lưới an toàn
 *    cuối cùng cho ROM giết mạnh (HyperOS).
 * 4. Sau khi khởi động lại máy (BOOT_COMPLETED) → bật lại nếu cờ đang bật.
 *
 * Giới hạn thật: ROM nội địa (HyperOS/MIUI) còn cần **Autostart** + **miễn tối ưu pin**; app có
 * nút mở thẳng hai trang cài đặt đó. Không có cách nào vượt quyền hệ thống — chỉ giảm khả năng bị giết.
 */
object StandbyWatchdog {

    private const val ACTION_CHECK = "vn.duymoicode.handcontrol.STANDBY_CHECK"
    private const val REQUEST_CODE = 4211
    private const val INTERVAL_MS = 15 * 60 * 1000L

    /** Hẹn kiểm tra sớm sau khi app bị vuốt (phục hồi nhanh nếu ROM giết service). */
    fun scheduleSoon(context: Context, delayMs: Long = 120_000L) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching {
            alarm.setAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + delayMs,
                pendingIntent(context)
            )
        }
        DiagnosticLogger.log("WATCHDOG", "hẹn kiểm tra lại sau 2 phút")
    }

    fun schedule(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = pendingIntent(context)
        // setAndAllowWhileIdle: chạy được cả khi máy ngủ, không cần quyền SCHEDULE_EXACT_ALARM.
        runCatching {
            alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, nextAt(), pending)
        }.onFailure { error ->
            DiagnosticLogger.log("WATCHDOG", "không đặt được hẹn giờ", "${error.message}")
        }
        DiagnosticLogger.log("WATCHDOG", "đã đặt kiểm tra mỗi 15 phút")
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { alarm.cancel(pendingIntent(context)) }
        DiagnosticLogger.log("WATCHDOG", "đã huỷ kiểm tra định kỳ")
    }

    /** Bật lại service nếu cần. Trả về true nếu đã ra lệnh bật. */
    fun ensureRunning(context: Context): Boolean {
        if (!PointerSettings.isBackgroundEnabled(context)) return false
        if (HandPointerService.isRunning) return false
        if (!PointerSettings.isStandbyOn(context)) {
            // Chạy nền bền luôn đi kèm chế độ chờ cảm biến.
            PointerSettings.setStandbyOn(context, true)
        }
        return runCatching {
            HandPointerService.startStandby(context)
            DiagnosticLogger.log("WATCHDOG", "service không chạy → bật lại chế độ chờ")
            true
        }.getOrElse { error ->
            DiagnosticLogger.log("WATCHDOG", "không bật lại được", "${error.javaClass.simpleName}")
            false
        }
    }

    private fun nextAt(): Long = SystemClock.elapsedRealtime() + INTERVAL_MS

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, StandbyWatchdogReceiver::class.java).setAction(ACTION_CHECK)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, flags)
    }

    const val ACTION_CHECK_INTERNAL = ACTION_CHECK
}

/** Nhận hẹn giờ và lệnh khởi động lại máy để bật lại chế độ chờ nếu người dùng đã bật chạy nền. */
class StandbyWatchdogReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != StandbyWatchdog.ACTION_CHECK_INTERNAL && action != Intent.ACTION_BOOT_COMPLETED) {
            return
        }
        DiagnosticLogger.init(context)
        val running = StandbyWatchdog.ensureRunning(context)
        // Hẹn giờ một lần rồi tự đặt lại (setAndAllowWhileIdle không lặp).
        if (PointerSettings.isBackgroundEnabled(context)) StandbyWatchdog.schedule(context)
        DiagnosticLogger.log(
            "WATCHDOG",
            if (running) "đã bật lại chế độ chờ" else "kiểm tra: không cần bật",
            "action=$action"
        )
    }
}
