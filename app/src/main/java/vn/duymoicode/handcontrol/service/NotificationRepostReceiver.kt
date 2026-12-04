package vn.duymoicode.handcontrol.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Thông báo thường trực bị người dùng vuốt bỏ (Android 13+ cho phép) → báo service **đăng lại**.
 *
 * Không làm gì nếu service đã dừng: khi đó thông báo không còn cần thiết.
 */
class NotificationRepostReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!HandPointerService.isRunning) return
        runCatching { HandPointerService.startStandby(context) }
    }
}
