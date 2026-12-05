package vn.duymoicode.handcontrol.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import java.util.Locale

// ---------------------------------------------------------------------------
// Bảng màu: kính tối hơi trong, chữ trắng ấm, nhấn cyan.
// ---------------------------------------------------------------------------
val Cyan = Color(0xFF4DE1FF)
val Good = Color(0xFF6BE59A)
val Warn = Color(0xFFFFC46B)
val Bad = Color(0xFFFF8A80)
val TextDim = Color(0xFF9FB3C8)
val TextWarm = Color(0xFFF4EFE8)
val PanelBg = Color(0xFF0E1A22)
val AppBg = Color(0xFF04080C)

/** Bo góc dùng chung cho thẻ kính. */
private val CardShape = RoundedCornerShape(20.dp)

/** Trạng thái Haze dùng chung: nền là nguồn, mỗi thẻ kính lấy mẫu từ đó. */
val LocalHazeState = staticCompositionLocalOf<HazeState?> { null }

@Composable
fun HandControlTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Cyan,
            background = AppBg,
            surface = PanelBg,
            onPrimary = Color.Black,
            onSurface = Color.White
        ),
        content = content
    )
}

// ---------------------------------------------------------------------------
// Nền động: gradient + 3 đốm sáng trôi chậm. Đây là lớp mà kính sẽ làm mờ.
// ---------------------------------------------------------------------------

/**
 * Nền toàn màn hình. Truyền [hazeState] để các thẻ [Section] phía trên lấy mẫu và làm mờ.
 * Đốm sáng trôi rất chậm (14–22 s/vòng) nên không tốn pin và không gây chú ý.
 */
@Composable
fun GlassBackground(hazeState: HazeState, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "bg")
    val driftA by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(18_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "a"
    )
    val driftB by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(22_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "b"
    )
    val driftC by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "c"
    )

    Canvas(
        modifier
            .background(AppBg)
            .hazeSource(hazeState)
    ) {
        val w = size.width
        val h = size.height
        val r = maxOf(w, h)

        fun blob(color: Color, cx: Float, cy: Float, radius: Float) = drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color, Color.Transparent),
                center = Offset(cx, cy),
                radius = radius
            ),
            radius = radius,
            center = Offset(cx, cy)
        )

        // Đốm sáng giảm alpha để nền tối hơn hẳn (trước: 0x66/0x55/0x44).
        blob(Color(0x3D3AA8D8), w * (0.15f + 0.55f * driftA), h * (0.12f + 0.20f * driftB), r * 0.55f)
        blob(Color(0x336F5BD6), w * (0.85f - 0.50f * driftB), h * (0.45f + 0.15f * driftC), r * 0.60f)
        blob(Color(0x2830D0A0), w * (0.30f + 0.40f * driftC), h * (0.88f - 0.18f * driftA), r * 0.50f)
    }
}

// ---------------------------------------------------------------------------
// Thẻ kính
// ---------------------------------------------------------------------------

/**
 * Thẻ có tiêu đề, dùng chung cho mọi màn hình. Có [LocalHazeState] thì là kính mờ thật; không có
 * thì rơi về nền đặc nhẹ (API < 31 hoặc chưa dựng nền) để chữ vẫn đọc được.
 */
@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val haze = LocalHazeState.current
    val glass = if (haze != null) {
        Modifier.hazeEffect(
            state = haze,
            style = HazeStyle(
                backgroundColor = PanelBg.copy(alpha = 0.55f),
                tints = listOf(HazeTint(Color.White.copy(alpha = 0.05f))),
                blurRadius = 22.dp,
                noiseFactor = 0.02f
            )
        )
    } else {
        Modifier.background(PanelBg.copy(alpha = 0.92f))
    }

    Column(
        Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .then(glass)
            .border(
                BorderStroke(
                    1.dp,
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.28f), Color.White.copy(alpha = 0.04f))
                    )
                ),
                CardShape
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = Cyan,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp
        )
        Spacer(Modifier.size(8.dp))
        content()
    }
}

/** Dòng nhãn – giá trị. Màu giá trị đổi mượt khi trạng thái đổi. */
@Composable
fun InfoRow(label: String, value: String, color: Color = TextWarm, mono: Boolean = false) {
    val animated by animateColorAsState(color, tween(320), label = "rowColor")
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextDim)
        Spacer(Modifier.width(10.dp))
        Spacer(Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = animated,
            fontSize = if (mono) 12.sp else 13.sp
        )
    }
}

/** Nhãn trạng thái. [pulse] = true thì nhấp nháy dịu (dùng cho "ĐANG CHẠY"). */
@Composable
fun Badge(text: String, color: Color, pulse: Boolean = false) {
    val animated by animateColorAsState(color, tween(320), label = "badgeColor")
    val transition = rememberInfiniteTransition(label = "badgePulse")
    val breathe by transition.animateFloat(
        1f, 0.62f,
        infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breathe"
    )
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = Color(0xFF06121A),
        modifier = Modifier
            .alpha(if (pulse) breathe else 1f)
            .clip(RoundedCornerShape(9.dp))
            .background(animated)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    )
}

@Composable
fun Hint(text: String, color: Color = TextDim) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
fun ActionRow(vararg buttons: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        buttons.forEach { it() }
    }
}

/** Hàng nút có khoảng cách đều; thay cho `Row(horizontalArrangement = spacedBy(8.dp))` lặp lại. */
@Composable
fun ButtonRow(topPadding: Int = 0, content: @Composable () -> Unit) {
    Row(
        Modifier.padding(top = topPadding.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

/** Nút gọn: cyan khi chính, kính tối khi phụ, xám khi tắt. Nhấn xuống co nhẹ bằng spring. */
@Composable
fun ActionButton(
    text: String,
    enabled: Boolean = true,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    var pressed by remember { mutableStateOf(false) }
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "press"
    )
    val bg = when {
        !enabled -> Color(0x331A242C)
        primary -> Cyan
        else -> Color.White.copy(alpha = 0.09f)
    }
    val fg = when {
        !enabled -> Color(0xFF61707C)
        primary -> Color(0xFF04121A)
        else -> TextWarm
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = Modifier
            .scale(scale)
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .then(
                if (primary || !enabled) Modifier
                else Modifier.border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(13.dp))
            )
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { if (enabled) onClick() }
                )
            }
            .padding(horizontal = 13.dp, vertical = 8.dp)
    )
}

@Composable
fun Gap(height: Int) {
    Box(Modifier.size(height.dp))
}

// ---------------------------------------------------------------------------
// Định dạng số dùng chung (thay cho String.format(Locale.US, …) lặp ở nhiều màn hình)
// ---------------------------------------------------------------------------
fun fmt0(v: Float): String = String.format(Locale.US, "%.0f", v)
fun fmt1(v: Float): String = String.format(Locale.US, "%.1f", v)
fun fmt2(v: Float): String = String.format(Locale.US, "%.2f", v)

/** Cung cấp [HazeState] cho mọi [Section] bên trong. */
@Composable
fun ProvideGlass(state: HazeState, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHazeState provides state, content = content)
}

/**
 * Dòng có công tắc: bấm cả dòng để đổi trạng thái, không cần nút riêng.
 * Dùng cho các setting bật/tắt (gương, lật xương, quay 180°…).
 */
@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    onChange: () -> Unit,
    /** Chữ hiện bên phải công tắc. Mặc định "bật" / "tắt". */
    onText: String = "bật",
    offText: String = "tắt"
) {
    val tint by animateColorAsState(if (checked) Cyan else TextDim, tween(260), label = "toggleTint")
    val fill by animateFloatAsState(
        if (checked) 1f else 0f,
        spring(Spring.DampingRatioLowBouncy, Spring.StiffnessMediumLow),
        label = "toggleFill"
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onChange
            )
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = if (checked) TextWarm else TextDim)
        Spacer(Modifier.weight(1f))
        Text(
            if (checked) onText else offText,
            style = MaterialTheme.typography.bodySmall,
            color = tint
        )
        Spacer(Modifier.width(8.dp))
        // Rãnh công tắc
        Box(
            Modifier
                .width(38.dp)
                .height(21.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(Color.White.copy(alpha = 0.10f + 0.16f * fill))
                .border(
                    1.dp,
                    if (checked) Cyan.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.16f),
                    RoundedCornerShape(11.dp)
                ),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            // Núm công tắc
            Box(
                Modifier
                    .padding(horizontal = 3.dp)
                    .size(15.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (checked) Cyan else Color(0xFF7E8A95))
            )
        }
    }
}
