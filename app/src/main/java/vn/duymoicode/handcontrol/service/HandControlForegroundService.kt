package vn.duymoicode.handcontrol.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import vn.duymoicode.handcontrol.MainActivity
import vn.duymoicode.handcontrol.R
import vn.duymoicode.handcontrol.camera.CameraController
import vn.duymoicode.handcontrol.data.Phase0State
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.sensor.ProximityMonitor

/**
 * Prototype Phase 0 cho **camera foreground service**.
 *
 * Điểm mấu chốt cần kiểm chứng trên máy thật: service được khởi động từ lúc Activity còn hiển thị
 * (đúng luật "while-in-use" của Android 14), sau đó người dùng chuyển sang ứng dụng khác — camera
 * có còn trả khung hình không?
 *
 * Service này **không** cố lách giới hạn nền: nó chỉ chạy khi người dùng bấm nút trong ứng dụng.
 * Nếu hệ thống chặn (màn hình tắt/khoá), camera sẽ ngừng và ta ghi lại đúng hiện tượng.
 */
class HandControlForegroundService : Service() {

    private var camera: CameraController? = null
    private var proximity: ProximityMonitor? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var paused = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val on = intent?.action == Intent.ACTION_SCREEN_ON
            proximity?.noteScreenInteractive(on)
            DiagnosticLogger.log("SYS", if (on) "màn hình BẬT" else "màn hình TẮT")
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                DiagnosticLogger.log("SVC", "người dùng bấm Dừng")
                stopEverything()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                paused = true
                // Bỏ hẳn controller: mỗi controller có executor riêng, đã shutdown thì không dùng lại.
                runCatching { camera?.stop() }
                camera = null
                Phase0State.updateService { it.copy(state = "PAUSED", sinceMs = SystemClock.uptimeMillis()) }
                DiagnosticLogger.log("SVC", "tạm dừng: đã đóng camera")
                notify("Đã tạm dừng · camera đóng")
                return START_STICKY
            }
            ACTION_RESUME -> {
                paused = false
                startCameraIfPossible()
                Phase0State.updateService { it.copy(state = "RUNNING", sinceMs = SystemClock.uptimeMillis()) }
                return START_STICKY
            }
            else -> {
                startForegroundNow()
                startWork()
                return START_STICKY
            }
        }
    }

    private fun startForegroundNow() {
        val notification = buildNotification("Đang chạy · camera trước")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startWork() {
        Phase0State.updateService {
            it.copy(state = "RUNNING", sinceMs = SystemClock.uptimeMillis(), note = "")
        }
        DiagnosticLogger.log(
            "SVC",
            "foreground service đã chạy",
            "type=camera|specialUse · SDK=${Build.VERSION.SDK_INT}"
        )
        proximity = proximity ?: ProximityMonitor(this, source = "SVC").also { it.start() }
        startCameraIfPossible()
        ticker?.cancel()
        ticker = scope.launch {
            while (true) {
                delay(1_000)
                camera?.checkStall()
            }
        }
    }

    private fun startCameraIfPossible() {
        val controller = camera ?: CameraController(this).also { camera = it }
        runCatching { controller.start() }.onFailure { error ->
            Phase0State.updateCamera { it.copy(running = false, error = error.message) }
            DiagnosticLogger.log("CAM", "không mở được camera", error.message ?: "")
        }
    }

    private fun stopEverything() {
        ticker?.cancel()
        ticker = null
        runCatching { camera?.stop() }
        camera = null
        runCatching { proximity?.stop() }
        proximity = null
        Phase0State.updateService { it.copy(state = "DISABLED", sinceMs = SystemClock.uptimeMillis()) }
        Phase0State.resetCamera()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        runCatching { stopSelf() }
    }

    override fun onDestroy() {
        ticker?.cancel()
        runCatching { camera?.stop() }
        runCatching { proximity?.stop() }
        runCatching { unregisterReceiver(screenReceiver) }
        Phase0State.updateService { it.copy(state = "DISABLED") }
        DiagnosticLogger.log("SVC", "service bị huỷ")
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        DiagnosticLogger.log("SVC", "ứng dụng bị đẩy khỏi danh sách gần đây")
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ------------------------------------------------------------------ thông báo

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Hand Control (thử nghiệm)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Trạng thái camera và cảm biến của bản thử nghiệm Phase 0"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val pause = PendingIntent.getService(
            this, 1,
            Intent(this, HandControlForegroundService::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val resume = PendingIntent.getService(
            this, 2,
            Intent(this, HandControlForegroundService::class.java).setAction(ACTION_RESUME),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 3,
            Intent(this, HandControlForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hand)
            .setContentTitle("Hand Control · Phase 0")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Tạm dừng", pause)
            .addAction(0, "Tiếp tục", resume)
            .addAction(0, "Dừng", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun notify(text: String) {
        val manager = getSystemService(NotificationManager::class.java)
        runCatching { manager.notify(NOTIFICATION_ID, buildNotification(text)) }
    }

    companion object {
        private const val CHANNEL_ID = "handcontrol.phase0"
        private const val NOTIFICATION_ID = 4101

        const val ACTION_START = "vn.duymoicode.handcontrol.START"
        const val ACTION_PAUSE = "vn.duymoicode.handcontrol.PAUSE"
        const val ACTION_RESUME = "vn.duymoicode.handcontrol.RESUME"
        const val ACTION_STOP = "vn.duymoicode.handcontrol.STOP"

        /** Phải gọi khi Activity còn hiển thị — đúng luật foreground-service của Android 14. */
        fun start(context: Context) {
            val intent = Intent(context, HandControlForegroundService::class.java)
                .setAction(ACTION_START)
            ContextCompat.startForegroundService(context, intent)
        }

        fun command(context: Context, action: String) {
            val intent = Intent(context, HandControlForegroundService::class.java).setAction(action)
            runCatching { context.startService(intent) }
        }
    }
}
