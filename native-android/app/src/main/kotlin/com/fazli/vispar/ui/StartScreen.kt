package com.fazli.vispar.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.Outside
import com.fazli.vispar.REPOSITORY
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.NetStatus
import com.fazli.vispar.core.StartStep
import com.fazli.vispar.core.StepState
import com.fazli.vispar.core.UpdateCheck
import com.fazli.vispar.core.startSteps
import kotlin.math.PI
import kotlin.math.cos

private class Trouble(val title: String, val body: String, val tips: List<String>)

private val Offline = Trouble(
    "اینترنت وصل نیست",
    "اتصال دستگاهتان را بررسی کنید. تا وصل شدن، خودکار دوباره تلاش می‌کنیم.",
    listOf("Wi‑Fi یا داده‌ی همراه را روشن کنید", "اگر VPN دارید، قطع و وصلش کنید"),
)
private val ServerDown = Trouble(
    "سرور در دسترس نیست",
    "اینترنت وصل است اما به سرور محتوا نرسیدیم. ممکن است آدرس سرور تغییر کرده یا فیلتر شده باشد.",
    listOf(
        "در صورت انتشار نسخه‌ی جدید، همین‌جا به شما اطلاع داده می‌شود",
        "چند ثانیه صبر و دوباره تلاش کنید",
        "کتابخانه‌ی شما بدون اینترنت هم باز می‌شود",
    ),
)

/** `Easing.inOut(Easing.sin)` and `Easing.inOut(Easing.quad)` of the Expo app. */
private val Sway = Easing { ((1 - cos(it * PI)) / 2).toFloat() }
private val Sweep = Easing { if (it < 0.5f) 2 * it * it else 1 - 2 * (1 - it) * (1 - it) }

/** The length of the strokes of the V. */
private const val V_LENGTH = 106f

/**
 * The first page: the V draws itself, the play button pops in, the name rises, and the steps tick off. Without
 * internet or without the server it says so, with a new version if there is one, another try, or going on offline.
 */
@Composable
fun StartScreen(app: VisparApp, outside: Outside) {
    val start by app.start.value.collectAsStateWithLifecycle()
    val still = reducedMotion
    val failed = start.status != NetStatus.CHECKING
    val draw = remember { Animatable(if (still) 1f else 0f) }
    val pop = remember { Animatable(if (still) 1f else 0f) }
    val rise = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect listOf(draw, pop, rise).forEach { it.snapTo(1f) }
        draw.animateTo(1f, tween(650, easing = EaseOut))
        // Friction 5 and tension 120.
        pop.animateTo(1f, spring(dampingRatio = 0.351f, stiffness = 519.8f, visibilityThreshold = 0.001f))
        rise.animateTo(1f, tween(500, easing = EaseOut))
    }
    Box(Modifier.fillMaxSize().background(colors.bg).clipToBounds().semantics { liveRegion = LiveRegionMode.Polite }) {
        Light(failed, still)
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val scroll = rememberScrollState()
        BoxWithConstraints(Modifier.fillMaxSize().scrollsPastControls(scroll)) {
            Column(
                Modifier
                    .verticalScroll(scroll)
                    .fillMaxWidth()
                    .heightIn(min = maxHeight)
                    .padding(start = 32.dp, end = 32.dp, top = top + 24.dp, bottom = bottom + 56.dp),
                Arrangement.Center,
                Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(150.dp), Alignment.Center) {
                    if (failed) Box(Modifier.graphicsLayer { alpha = rise.value }) { Icon(Icons.WIFI_OFF, 96, colors.danger, 1.5f) } else Mark(draw.asState(), pop.asState())
                }
                Column(
                    Modifier
                        .padding(top = 6.dp)
                        .widthIn(max = 440.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = rise.value
                            translationY = (1 - rise.value) * 16.dp.toPx()
                        },
                    Arrangement.spacedBy(8.dp),
                    Alignment.CenterHorizontally,
                ) {
                    if (failed) Troubled(app, outside, start.status == NetStatus.SERVER) else Steps(app, still)
                }
            }
        }
        Txt(
            "ehsanfazli.ir",
            Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 16.dp).graphicsLayer { alpha = rise.value },
            size = 11f, color = colors.muted, align = TextAlign.Center,
        )
    }
}

/** Soft light that drifts behind everything. React Native swaps left and right here, so the sides are those of the running app. */
@Composable
private fun Light(failed: Boolean, still: Boolean) {
    val drift = if (still) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "light").animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = Sway), RepeatMode.Reverse), label = "light")
    val tint = if (failed) colors.danger else Color(0xFFF2B544)
    val low = if (failed) Color(0xFFFF6B6B) else Color(0xFFDB8520)
    Canvas(
        Modifier.fillMaxSize().graphicsLayer {
            translationX = (-40 + 80 * drift.value).dp.toPx()
            translationY = (20 - 40 * drift.value).dp.toPx()
        },
    ) {
        fun glow(radius: Float, color: Color, opacity: Float, at: Offset) =
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = opacity), color.copy(alpha = 0f)), at, radius), radius, at)
        val big = 280.dp.toPx()
        val middle = 260.dp.toPx()
        glow(big, tint, 0.22f, Offset(-0.18f * size.width + big, 0.08f * size.height + big))
        glow(middle, low, 0.16f, Offset(1.22f * size.width - middle, 1.12f * size.height - middle))
        glow(190.dp.toPx(), tint, 0.2f, center)
    }
}

@Composable
private fun Mark(draw: State<Float>, pop: State<Float>) {
    Canvas(Modifier.size(150.dp)) {
        val u = size.width / 100f
        val v = Path().apply {
            moveTo(24 * u, 27 * u)
            lineTo(50 * u, 73 * u)
            lineTo(76 * u, 27 * u)
        }
        val gold = Brush.radialGradient(0f to Color(0xFFFFE0A0), 0.55f to Color(0xFFF2B544), 1f to Color(0xFFDB8520), center = Offset(50 * u, 50 * u), radius = 60 * u)
        val dash = PathEffect.dashPathEffect(floatArrayOf(V_LENGTH * u, V_LENGTH * u), V_LENGTH * (1 - draw.value) * u)
        drawPath(v, gold, style = Stroke(11 * u, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = dash))
    }
    Canvas(
        Modifier.size(150.dp).graphicsLayer {
            alpha = pop.value.coerceIn(0f, 1f)
            scaleX = 0.2f + 0.8f * pop.value
            scaleY = scaleX
        },
    ) {
        val u = size.width / 100f
        val triangle = Path().apply {
            moveTo(43.5f * u, 31 * u)
            lineTo(43.5f * u, 47 * u)
            lineTo(57 * u, 39 * u)
            close()
        }
        drawPath(triangle, Color(0xFFF7F3EA))
        drawPath(triangle, Color(0xFFF7F3EA), style = Stroke(3.2f * u, join = StrokeJoin.Round))
    }
}

@Composable
private fun ColumnScope.Steps(app: VisparApp, still: Boolean) {
    val net by app.connection.value.collectAsStateWithLifecycle()
    val updates by app.updates.value.collectAsStateWithLifecycle()
    Txt("ویسپار", Modifier.semantics { heading() }, size = 44f, weight = 800, line = 1.2f, align = TextAlign.Center)
    Txt("فیلم و سریال، هر جا و هر دستگاه", size = 14f, color = colors.text2, align = TextAlign.Center)
    Column(Modifier.padding(top = 28.dp), Arrangement.spacedBy(10.dp)) {
        startSteps(net.phase, net.status, updates.status, updates.offer?.let { format.version(it.release.tagName) }.orEmpty()).forEach { Step(it) }
    }
    val sweep = if (still) remember { mutableFloatStateOf(0f) } else rememberInfiniteTransition(label = "busy").animateFloat(0f, 1f, infiniteRepeatable(tween(1500, easing = Sweep)), label = "busy")
    Box(Modifier.padding(top = 22.dp).size(160.dp, 3.dp).clip(RoundedCornerShape(2.dp)).background(colors.line)) {
        Box(Modifier.size(64.dp, 3.dp).graphicsLayer { translationX = (-64 + 224 * sweep.value).dp.toPx() }.background(colors.accent, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun Step(step: StartStep) = Row(
    Modifier.alpha(if (step.state == StepState.WAIT) 0.4f else 1f),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    val done = step.state == StepState.DONE
    val ring = if (step.state == StepState.RUN) colors.accent else colors.lineStrong
    if (step.state == StepState.WARN) {
        Icon(Icons.ALERT, 18, colors.muted)
    } else {
        Box(Modifier.size(18.dp).then(if (done) Modifier.background(colors.accent, CircleShape) else Modifier.border(2.dp, ring, CircleShape)), Alignment.Center) {
            if (done) Icon(Icons.CHECK, 12, colors.onAccent, 3f)
        }
    }
    Txt(
        step.label,
        size = 13f,
        weight = if (step.state == StepState.RUN || step.highlight) 700 else 500,
        color = if (step.highlight) colors.accentText else if (step.state == StepState.WAIT) colors.muted else colors.text2,
    )
}

@Composable
private fun ColumnScope.Troubled(app: VisparApp, outside: Outside, serverDown: Boolean) {
    val updates by app.updates.value.collectAsStateWithLifecycle()
    val trouble = if (serverDown) ServerDown else Offline
    val release = updates.ready?.release?.takeIf { serverDown }
    Txt(trouble.title, Modifier.semantics { heading() }, size = 24f, weight = 800, align = TextAlign.Center)
    Txt(trouble.body, size = 14f, color = colors.text2, align = TextAlign.Center)
    if (release != null) {
        Panel(colors.accent, 1.5.dp, 14.dp, 16.dp, Arrangement.spacedBy(6.dp)) {
            Line(Icons.DOWNLOAD, 18, colors.accentText) {
                Txt("نسخه‌ی جدید ویسپار (${format.version(release.tagName)}) آماده است", it, size = 14f, weight = 800, color = colors.accentText)
            }
            Txt("ممکن است آدرس سرور یا مشکل دسترسی در این نسخه برطرف شده باشد. تغییرات نسخه را ببینید و به‌روزرسانی کنید.", Modifier.fillMaxWidth(), size = 12f, color = colors.text2, line = 1.7f)
        }
    }
    if (serverDown && updates.status == UpdateCheck.CHECKING) {
        Panel(colors.line, 1.dp, 14.dp, 14.dp, Arrangement.Top, vertical = 10.dp) {
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Wheel(colors.accent)
                Txt("در حال بررسی نسخه‌ی جدید برای رفع مشکل دسترسی…", Modifier.weight(1f), size = 12f, weight = 600, color = colors.text2)
            }
        }
    }
    if (serverDown && updates.status == UpdateCheck.ERROR) {
        Panel(colors.line, 1.dp, 12.dp, 14.dp, Arrangement.spacedBy(8.dp)) {
            Line(Icons.ALERT, 16, colors.muted) {
                Txt("بررسی خودکار به‌روزرسانی ناموفق بود. می‌توانید آخرین نسخه را مستقیم از گیت‌هاب ببینید.", it, size = 12f, color = colors.text2)
            }
            Button({ outside.browse("$REPOSITORY/releases/latest") }, Modifier.fillMaxWidth(), text = "مشاهده‌ی نسخه‌ها در گیت‌هاب", icon = Icons.GITHUB, look = ButtonLook.GHOST)
        }
    }
    if (release == null) {
        Panel(colors.line, 1.dp, 14.dp, 16.dp, Arrangement.spacedBy(6.dp)) {
            for (tip in trouble.tips) Line(Icons.INFO, 14, colors.muted) { Txt(tip, it, size = 12f, color = colors.text2) }
        }
    }
    FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(12.dp)) {
        if (release != null) Button(app.updates::open, Modifier.takesFocus(), text = "مشاهده و دریافت به‌روزرسانی", icon = Icons.DOWNLOAD, large = true)
        Button(app.start::retry, Modifier.takesFocus(release == null), text = "تلاش دوباره", icon = Icons.REFRESH, look = if (release != null) ButtonLook.SURFACE else ButtonLook.PRIMARY, large = true)
        Button(app.start::goOn, text = "ادامه بدون اتصال", look = if (release != null) ButtonLook.GHOST else ButtonLook.SURFACE, large = true)
    }
}

@Composable
private fun Panel(border: Color, width: Dp, padding: Dp, radius: Dp, arrangement: Arrangement.Vertical, vertical: Dp = padding, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(radius)
    Column(
        Modifier
            .padding(top = 10.dp)
            .fillMaxWidth()
            .background(colors.surface, shape)
            .then(if (width > 1.dp) Modifier.border(width, border, shape) else Modifier.outline(border, shape))
            .padding(horizontal = padding + width, vertical = vertical + width),
        arrangement,
        content = content,
    )
}

@Composable
private fun Line(icon: Icons, size: Int, color: Color, text: @Composable (Modifier) -> Unit) = Row(
    Modifier.fillMaxWidth(),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically,
) {
    Icon(icon, size, color)
    text(Modifier.weight(1f))
}

private val Alarm = Color(0xFFB3261E)

/** Above the pages when the connection is lost later on. It takes room of its own, or it would lie over their buttons. `onLeft`: it went away with the remote on it. */
@Composable
fun OfflineStrip(app: VisparApp, onLeft: () -> Unit) {
    val net by app.connection.value.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val dark = colors.dark
    if (activity != null) {
        val bars = remember(activity) { WindowCompat.getInsetsController(activity.window, activity.window.decorView) }
        LaunchedEffect(dark) { bars.isAppearanceLightStatusBars = false }
        DisposableEffect(dark) { onDispose { bars.isAppearanceLightStatusBars = !dark } }
    }
    var focused by remember { mutableStateOf(false) }
    // As it was last drawn: when the strip goes, its button has lost the remote already.
    val drawn = remember { booleanArrayOf(false) }
    SideEffect { drawn[0] = focused }
    val left by rememberUpdatedState(onLeft)
    DisposableEffect(Unit) { onDispose { if (drawn[0]) left() } }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + if (window.isTv) 12.dp else 4.dp
    Row(
        Modifier
            .fillMaxWidth()
            .background(Alarm)
            .onFocusChanged { focused = it.hasFocus }
            .semantics { liveRegion = LiveRegionMode.Assertive }
            .padding(start = 16.dp, end = 16.dp, top = top, bottom = 4.dp),
        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.WIFI_OFF, 16, Color.White)
        Txt(
            when (net.status) {
                NetStatus.CHECKING -> "در حال بررسی اتصال…"
                NetStatus.SERVER -> "سرور در دسترس نیست"
                else -> "اینترنت قطع است"
            },
            size = 13f, weight = 700, color = Color.White,
        )
        Focusable({ app.connection.check() }, ring = false, label = "تلاش دوباره") { focused ->
            Box(Modifier.heightIn(min = 40.dp).background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp), Alignment.Center) {
                Txt("تلاش دوباره", size = 13f, weight = 800, color = if (focused) Alarm else Color.White, underline = true)
            }
        }
    }
}
