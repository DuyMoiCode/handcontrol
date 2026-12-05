package vn.duymoicode.handcontrol

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import vn.duymoicode.handcontrol.ui.Bad
import vn.duymoicode.handcontrol.ui.Badge
import vn.duymoicode.handcontrol.ui.GlassBackground
import vn.duymoicode.handcontrol.ui.Good
import vn.duymoicode.handcontrol.ui.ProvideGlass
import vn.duymoicode.handcontrol.ui.TextDim
import vn.duymoicode.handcontrol.ui.TextWarm
import vn.duymoicode.handcontrol.accessibility.HandControlAccessibilityService
import vn.duymoicode.handcontrol.data.Phase0State
import vn.duymoicode.handcontrol.diagnostics.DiagnosticLogger
import vn.duymoicode.handcontrol.interaction.PreviewTransform
import vn.duymoicode.handcontrol.sensor.ProximityMonitor
import vn.duymoicode.handcontrol.service.HandControlForegroundService
import vn.duymoicode.handcontrol.service.HandPointerService
import vn.duymoicode.handcontrol.service.StandbyWatchdog
import vn.duymoicode.handcontrol.settings.PointerSettings
import vn.duymoicode.handcontrol.ui.CameraTestScreen
import vn.duymoicode.handcontrol.ui.Cyan
import vn.duymoicode.handcontrol.ui.HandControlTheme
import vn.duymoicode.handcontrol.ui.LogScreen
import vn.duymoicode.handcontrol.ui.PointerScreen
import vn.duymoicode.handcontrol.ui.ProximityScreen

/**
 * Vỏ ứng dụng Phase 0: 4 tab chẩn đoán.
 *
 * Ứng dụng **không** tự bật dịch vụ trợ năng, không tự cấp quyền — mọi quyền đều do người dùng
 * bấm. Đây là bản đo khả năng thật của máy trước khi viết ứng dụng hoàn chỉnh.
 */
class MainActivity : ComponentActivity() {

    private lateinit var uiProximity: ProximityMonitor
    private var resumed by mutableStateOf(false)
    private var refreshTick by mutableIntStateOf(0)

    private val cameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        DiagnosticLogger.log("PERM", "quyền CAMERA", if (granted) "đã cấp" else "bị từ chối")
        refreshTick++
    }

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        DiagnosticLogger.log("PERM", "quyền thông báo", if (granted) "đã cấp" else "bị từ chối")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        uiProximity = ProximityMonitor(this, source = "UI")
        PointerSettings.init(this)
        // Android 13+: notification của foreground service cần quyền này.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            HandControlTheme {
                AppRoot(
                    activity = this,
                    resumed = resumed,
                    refreshTick = refreshTick,
                    onRequestCamera = { cameraPermission.launch(Manifest.permission.CAMERA) },
                    onStartProximity = { uiProximity.start() },
                    onStopProximity = { uiProximity.stop() }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Phase0State.appForeground = true
        resumed = true
        // Đồng bộ trạng thái thật với cấu hình đã lưu (tránh cảnh UI nói "tắt" mà service vẫn chạy,
        // hoặc ngược lại: đã bật chờ nhưng service đã bị ROM giết).
        val wantsStandby = PointerSettings.isStandbyOn(this)
        val wantsPointer = PointerSettings.isPointerOn(this)
        val gateText = Phase0State.gate.value
        val gateHealthy = gateText.contains("chờ cảm biến") || gateText.contains("kích hoạt") ||
            gateText.contains("kiểm tra") || gateText.contains("cần mở app")
        if (wantsStandby) {
            if (!HandPointerService.isRunning || !gateHealthy) {
                // App đang hiển thị nên được phép bật foreground service (giữ quyền camera).
                HandPointerService.startStandby(this)
            }
        } else if (wantsPointer) {
            // Con trỏ bật thủ công: service có thể đã chết (ROM kill) → bật lại con trỏ.
            if (!HandPointerService.isRunning || !Phase0State.pointerRunning.value) {
                HandPointerService.start(this)
            }
        } else if (HandPointerService.isRunning) {
            HandPointerService.stopStandby(this)
        }
        refreshTick++
        // Chỉ đo trực tiếp ở UI khi service không chạy (service tự đo khi chạy).
        if (Phase0State.service.value.state != "RUNNING") uiProximity.start()
    }

    override fun onPause() {
        Phase0State.appForeground = false
        resumed = false
        uiProximity.stop()
        super.onPause()
    }
}

@Composable
private fun AppRoot(
    activity: MainActivity,
    resumed: Boolean,
    refreshTick: Int,
    onRequestCamera: () -> Unit,
    onStartProximity: () -> Unit,
    onStopProximity: () -> Unit
) {
    val context = LocalContext.current
    val proximity by Phase0State.proximity.collectAsState()
    val service by Phase0State.service.collectAsState()
    val logEntries by DiagnosticLogger.entries.collectAsState()
    val pointerState by Phase0State.pointer.collectAsState()
    val pointerConfig by PointerSettings.config.collectAsState()
    val gate by Phase0State.gate.collectAsState()
    val pointerRunning by Phase0State.pointerRunning.collectAsState()
    // Khôi phục đúng trạng thái đã lưu: nếu KHÔNG bật chờ thì service/thông báo phải tắt.
    var gateOn by remember { mutableStateOf(PointerSettings.isStandbyOn(context)) }
    // Đồng bộ lại khi service tự đổi trạng thái (vd. bị kill rồi khôi phục) để hai nút không lệch.
    LaunchedEffect(pointerRunning) {
        if (!pointerRunning && gateOn && !PointerSettings.isStandbyOn(context)) gateOn = false
    }
    // "Đang chờ" chỉ đúng khi service THẬT SỰ chạy — tránh cảnh nút ghi "Tắt" mà máy không chạy gì.
    val gateActive = gateOn && pointerRunning
    val notifGranted = remember {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
    }
    var logOn by remember { mutableStateOf(DiagnosticLogger.enabled) }

    var tab by remember { mutableIntStateOf(0) }

    val hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
    val accessibilityEnabled = remember(refreshTick) {
        HandControlAccessibilityService.isEnabled(context)
    }
    val overlayGranted = remember(refreshTick) { Settings.canDrawOverlays(context) }

    val hazeState = remember { HazeState() }

    Box(Modifier.fillMaxSize()) {
        GlassBackground(hazeState, Modifier.fillMaxSize())
        ProvideGlass(hazeState) {
            // targetSdk 35 vẽ tràn viền → phải tự chừa thanh trạng thái/điều hướng
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                AppHeader(
                    status = when {
                        !hasCamera -> "THIẾU QUYỀN"
                        pointerRunning || service.state == "RUNNING" -> "ĐANG CHẠY"
                        else -> "CHƯA CHẠY"
                    },
                    color = when {
                        !hasCamera -> Bad
                        pointerRunning || service.state == "RUNNING" -> Good
                        else -> TextDim
                    },
                    pulse = hasCamera && (pointerRunning || service.state == "RUNNING")
                )
                GlassTabs(TAB_TITLES, selected = tab, onSelect = { tab = it })
                Spacer(Modifier.height(4.dp))

                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val dir = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(240)) + slideInHorizontally(tween(280)) { dir * it / 10 }) togetherWith
                            (fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { -dir * it / 10 })
                    },
                    label = "tab"
                ) { page ->
        when (page) {
            0 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                PointerScreen(
                    snapshot = pointerState,
                    gain = pointerConfig.gain,
                    pinchEnter = pointerConfig.pinchEnter,
                    dragGain = pointerConfig.dragGain,
                    touchEnabled = pointerConfig.touchEnabled,
                    onGainDown = {
                        PointerSettings.setGain(pointerConfig.gain - PointerSettings.STEP)
                    },
                    onGainUp = {
                        PointerSettings.setGain(pointerConfig.gain + PointerSettings.STEP)
                    },
                    onDragGainDown = {
                        PointerSettings.setDragGain(pointerConfig.dragGain - PointerSettings.DRAG_GAIN_STEP)
                    },
                    onDragGainUp = {
                        PointerSettings.setDragGain(pointerConfig.dragGain + PointerSettings.DRAG_GAIN_STEP)
                    },
                    onPinchDown = {
                        PointerSettings.setPinchEnter(pointerConfig.pinchEnter - PointerSettings.PINCH_STEP)
                    },
                    onPinchUp = {
                        PointerSettings.setPinchEnter(pointerConfig.pinchEnter + PointerSettings.PINCH_STEP)
                    },
                    hasCamera = hasCamera,
                    overlayGranted = overlayGranted,
                    a11yEnabled = accessibilityEnabled,
                    onStart = {
                        if (!overlayGranted) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        } else {
                            // Hai chế độ loại trừ: bật con trỏ thì tắt chờ trước.
                            PointerSettings.setStandbyOn(context, false)
                            StandbyWatchdog.cancel(context)
                            gateOn = false
                            HandPointerService.start(context)
                        }
                    },
                    onStop = { HandPointerService.stop(context) },
                    onOpenOverlaySettings = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                            )
                        }
                    },
                    onOpenAccessibilitySettings = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                    },
                    onToggleTap = { HandPointerService.toggleTap(context) },
                    gate = gate,
                    gateOn = gateActive,
                    notifGranted = notifGranted,
                    onBatteryOpt = { requestBatteryExemption(context) },
                    onAutostart = { openAutostartSettings(context) },
                    onToggleGate = {
                        if (gateOn) {
                            // Tắt chờ = tắt luôn chạy nền + xoá thông báo.
                            PointerSettings.setStandbyOn(context, false)
                            StandbyWatchdog.cancel(context)
                            HandPointerService.stopStandby(context)
                            gateOn = false
                        } else {
                            // Hai chế độ loại trừ: bật chờ thì tắt con trỏ thủ công trước.
                            if (pointerState.active) {
                                PointerSettings.setPointerOn(context, false)
                                HandPointerService.stop(context)
                            }
                            PointerSettings.setStandbyOn(context, true)
                            HandPointerService.startStandby(context)
                            StandbyWatchdog.schedule(context)
                            gateOn = true
                        }
                    }
                )
            }

            1 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                CameraTestScreen(
                    hasCamera = hasCamera,
                    pointerActive = pointerState.active,
                    transform = PreviewTransform(
                        previewMirror = pointerConfig.mirrorPreview,
                        skeletonMirror = pointerConfig.mirrorSkeleton,
                        rotate180 = pointerConfig.rotate180
                    ),
                    skeletonMirror = pointerConfig.mirrorSkeleton,
                    onToggleSkeleton = { PointerSettings.toggleSkeletonMirror() },
                    onRequestPermission = onRequestCamera,
                    onStopPointer = { HandPointerService.stop(context) },
                    onToggleMirror = { PointerSettings.toggleMirror() },
                    onToggleRotate = { PointerSettings.toggleRotate() }
                )
            }

            2 -> Column(Modifier.verticalScroll(rememberScrollState())) {
                ProximityScreen(
                    snapshot = proximity,
                    onStartTest = onStartProximity,
                    onStopTest = onStopProximity
                )
            }

            else -> LogScreen(
                entries = logEntries,
                onExport = {
                    val text = DiagnosticLogger.dumpNewestFirst()
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Hand Control · Phase 0 log")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    runCatching {
                        context.startActivity(Intent.createChooser(intent, "Gửi log"))
                    }
                },
                logEnabled = logOn,
                onToggleLog = {
                    logOn = !logOn
                    DiagnosticLogger.setEnabled(context, logOn)
                },
                onClear = { DiagnosticLogger.clear() },
                appInfo = listOf(
                    "Ứng dụng" to "Hand Control",
                    "Phiên bản" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    "Gói" to BuildConfig.APPLICATION_ID,
                    "Tác giả" to "Nguyễn Bá Duy",
                    "Mã nguồn" to "github.com/DuyMoiCode/handcontrol",
                    "Giấy phép" to "Xem/học · không thương mại",
                    "Thiết bị" to "${Build.MANUFACTURER} ${Build.MODEL}",
                    "Android" to "API ${Build.VERSION.SDK_INT} · ${Build.VERSION.RELEASE}"
                )
            )
        }
                }   // AnimatedContent
            }       // Column
        }           // ProvideGlass
    }               // Box
}

/** Tên 4 tab, đúng thứ tự trang trong [AppRoot]. */
private val TAB_TITLES = listOf("Con trỏ", "Test cam", "Cảm biến", "Nhật ký")

/** Tiêu đề app + nhãn trạng thái (nhấp nháy dịu khi đang chạy). */
@Composable
private fun AppHeader(status: String, color: Color, pulse: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "HAND CONTROL",
            style = MaterialTheme.typography.titleSmall,
            color = Cyan,
            letterSpacing = 2.sp,
            modifier = Modifier.weight(1f)
        )
        Badge(text = status, color = color, pulse = pulse)
    }
}

/**
 * Thanh tab dạng viên kính: nền mờ nhẹ, viên sáng trượt mượt tới tab đang chọn.
 * Chữ khóa một dòng nên không bao giờ bị bóp thành mỗi từ một dòng.
 */
@Composable
private fun GlassTabs(titles: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.035f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .padding(3.dp)
    ) {
        val slot = maxWidth / titles.size
        val offset by animateDpAsState(
            slot * selected,
            spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow),
            label = "tabPill"
        )
        Box(
            Modifier
                .offset(x = offset)
                .width(slot)
                .height(36.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(Brush.verticalGradient(listOf(Cyan.copy(alpha = 0.30f), Cyan.copy(alpha = 0.14f))))
                .border(1.dp, Cyan.copy(alpha = 0.55f), RoundedCornerShape(13.dp))
        )
        Row(Modifier.fillMaxWidth()) {
            titles.forEachIndexed { index, title ->
                val tint by animateColorAsState(
                    if (index == selected) TextWarm else TextDim, tween(220), label = "tabText"
                )
                Box(
                    Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.labelMedium,
                        color = tint,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/** Mở hộp thoại xin **miễn tối ưu pin** (ROM sẽ hỏi người dùng đồng ý). */
private fun requestBatteryExemption(context: Context) {
        runCatching {
            val intent = Intent(
                android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                android.net.Uri.parse("package:${context.packageName}")
            )
            context.startActivity(intent)
        }.onFailure {
            runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    /** Mở trang **Tự khởi động** của HyperOS/MIUI; máy khác thì mở thông tin ứng dụng. */
private fun openAutostartSettings(context: Context) {
        val miui = Intent().setComponent(
            android.content.ComponentName(
                "com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"
            )
        )
        val opened = runCatching { context.startActivity(miui); true }.getOrDefault(false)
        if (!opened) {
            runCatching {
                context.startActivity(
                    Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${context.packageName}")
                    )
                )
            }
        }
    }
