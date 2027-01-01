package com.fazli.vispar.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.Cues
import com.fazli.vispar.core.Decoder
import com.fazli.vispar.core.PlayStatus
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val Bright = Color(0xFFF4F1EA)
private val Dimmer = Color(0xFFC9C5D3)

/** The sizes of the player on this window. */
class PlayerSizes(val tv: Boolean, val big: Boolean, val short: Boolean, val compact: Boolean, val side: Dp, val top: Dp, val bottom: Dp, val width: Int, val height: Int) {
    val dial = if (short) 60 else if (tv) 98 else if (big) 86 else 72
    val tool = if (tv) 56 else 44
    val toolIcon = if (tv) 28 else 23
}

/** Time goes from left to right, also in a right-to-left app, and so do the buttons around it. */
@Composable
private fun LeftToRight(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@Composable
fun RoundButton(icon: Icons, label: String, onClick: () -> Unit, size: Int = 44, iconSize: Int = 23, filled: Boolean = false, modifier: Modifier = Modifier) = Focusable(
    onClick,
    modifier.size(size.dp).then(if (filled) Modifier.background(Color(0xFF1E212A).copy(alpha = 0.84f), CircleShape) else Modifier),
    ringRadius = (size / 2f).dp,
    label = label,
    contentAlignment = Alignment.Center,
) { Icon(icon, iconSize, Bright) }

@Composable
private fun PillButton(icon: Icons, text: String, label: String, onClick: () -> Unit, compact: Boolean, active: Boolean = false) {
    val tv = window.isTv
    val color = if (active) colors.accent else Color(0xFFF6F5FA)
    val shape = RoundedCornerShape(14.dp)
    Focusable(
        onClick,
        Modifier
            .height(if (tv) 56.dp else 44.dp)
            .defaultMinSize(minWidth = if (tv) 56.dp else 44.dp)
            .background(Color(0xFF202229).copy(alpha = 0.84f), shape)
            .outline(if (active) colors.accent else Color.White.copy(alpha = 0.13f), shape)
            .semantics { stateDescription = text },
        ringRadius = 14.dp,
        grow = tv,
        label = label,
        padding = PaddingValues(horizontal = if (compact) 1.dp else if (tv) 21.dp else 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, if (tv) 25 else 20, color)
            if (!compact) Txt(text, size = if (tv) 17f else 14f, weight = 700, color = color, maxLines = 1)
        }
    }
}

/** What the buttons do. */
class PlayerActions(
    val close: () -> Unit,
    val more: () -> Unit,
    val toggle: () -> Unit,
    /** Seconds forward, or back when negative. */
    val seekBy: (Int) -> Unit,
    val seekTo: (Double) -> Unit,
    val scrubbing: (Boolean) -> Unit,
    val seekFocused: (Boolean) -> Unit,
    val next: (() -> Unit)?,
    val speed: () -> Unit,
    val quality: () -> Unit,
    val subtitles: () -> Unit,
    val full: () -> Unit,
)

/** The bars over the picture. `seekFirst`: the remote starts on the time bar, else on the play button; on neither with `quiet`. */
@Composable
fun PlayerControls(
    decoder: Decoder,
    sizes: PlayerSizes,
    title: String,
    subtitle: String,
    /** Null while the file is still looked up. */
    quality: String?,
    subtitles: String,
    subtitlesOn: Boolean,
    skip: Int,
    full: Boolean,
    seekFirst: Boolean,
    quiet: Boolean,
    act: PlayerActions,
) = Box(Modifier.fillMaxSize()) {
    val (tv, big, short) = Triple(sizes.tv, sizes.big, sizes.short)
    val playing by decoder.playing.collectAsState()
    val status by decoder.status.collectAsState()
    val rate by decoder.rate.collectAsState()
    val muted by decoder.muted.collectAsState()
    val waiting = status == PlayStatus.LOADING
    val numbers = format

    Row(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color(0xFF05070C).copy(alpha = 0.96f), Color(0xFF05070C).copy(alpha = 0.54f), Color.Transparent)))
            .padding(start = sizes.side, end = sizes.side, top = sizes.top, bottom = if (short) 8.dp else if (big) 64.dp else 32.dp),
        horizontalArrangement = Arrangement.spacedBy(if (big) 18.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!tv) RoundButton(Icons.BACK, "بستن پخش", act.close, 44, 22, filled = true)
        Column(Modifier.weight(1f)) {
            Txt(title.ifEmpty { "ویسپار" }, Modifier.fillMaxWidth(), if (tv) 27f else if (big) 23f else 16f, 800, Color.White, 1.35f, 1)
            if (subtitle.isNotEmpty()) Txt(subtitle, Modifier.fillMaxWidth(), if (tv) 17f else 13f, color = Color(0xFFD1D4DF), maxLines = 1)
        }
        RoundButton(Icons.MORE, "گزینه‌های بیشتر", act.more, sizes.tool, sizes.toolIcon, filled = true)
    }

    // In the middle of the picture, however high the bars are.
    LeftToRight {
        Row(
            Modifier.align(Alignment.Center).offset(y = if (short) (-15).dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(if (tv) 60.dp else if (big) 46.dp else 26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val beside = if (tv) 72 else if (big) 60 else 48
            RoundButton(Icons.REWIND, "${numbers.num(skip)} ثانیه عقب", { act.seekBy(-skip) }, beside, if (big) 32 else 25, filled = true)
            Focusable(
                act.toggle,
                Modifier
                    .takesFocus(!seekFirst && !quiet)
                    .size(sizes.dial.dp)
                    .background(if (waiting) Color(0xFF181A21) else colors.accent, CircleShape)
                    .border(2.dp, Color.White.copy(alpha = 0.32f), CircleShape),
                ringRadius = (sizes.dial / 2f).dp,
                grow = tv,
                label = if (playing) "توقف" else "پخش",
                contentAlignment = Alignment.Center,
            ) {
                if (waiting) Wheel(colors.accent, large = true) else Icon(if (playing) Icons.PAUSE else Icons.PLAY, (sizes.dial * 0.43f).roundToInt(), colors.onAccent)
            }
            RoundButton(Icons.FORWARD, "${numbers.num(skip)} ثانیه جلو", { act.seekBy(skip) }, beside, if (big) 32 else 25, filled = true)
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF06080E).copy(alpha = 0.72f), Color(0xFF06080E).copy(alpha = 0.98f))))
                .padding(start = sizes.side, end = sizes.side, top = if (short) 8.dp else if (big) 64.dp else 36.dp, bottom = sizes.bottom),
            verticalArrangement = Arrangement.spacedBy(if (short) 3.dp else if (big) 16.dp else 10.dp),
        ) {
            SeekBar(decoder, act, seekFirst && !quiet)
            val compact = sizes.compact
            Row(Modifier.fillMaxWidth(), if (compact) Arrangement.SpaceBetween else Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                RoundButton(if (muted) Icons.MUTE else Icons.VOLUME, if (muted) "صدا روشن" else "بی‌صدا", { decoder.mute(!muted) }, sizes.tool, sizes.toolIcon)
                if (act.next != null) RoundButton(Icons.NEXT, "قسمت بعد", act.next, sizes.tool, sizes.toolIcon)
                if (!compact) Spacer(Modifier.weight(1f))
                PillButton(Icons.GAUGE, numbers.num("${speedText(rate)}×"), "سرعت پخش", act.speed, compact, active = rate != 1.0)
                if (quality != null) PillButton(Icons.LAYERS, quality, "کیفیت", act.quality, compact)
                PillButton(Icons.SUBTITLES, "زیرنویس · $subtitles", "زیرنویس", act.subtitles, compact, active = subtitlesOn)
                if (!tv) RoundButton(if (full) Icons.FULLSCREEN_EXIT else Icons.FULLSCREEN, if (full) "خروج از تمام‌صفحه" else "تمام‌صفحه", act.full)
            }
        }
    }
}

/** 1.0 as "1", 1.25 as it is. */
fun speedText(rate: Double): String = if (rate % 1 == 0.0) rate.toInt().toString() else rate.toString()

/** The time bar. On a TV the remote stops on it, and the player then takes left and right to seek. */
@Composable
private fun SeekBar(decoder: Decoder, act: PlayerActions, first: Boolean) {
    val tv = window.isTv
    val accent = colors.accent
    val numbers = format
    val time by decoder.time.collectAsState()
    val length by decoder.duration.collectAsState()
    /** Where the finger is, from 0 to 1. */
    var drag by remember { mutableStateOf<Float?>(null) }
    var focused by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val actions by rememberUpdatedState(act)
    val shown = drag ?: if (length > 0) (time / length).toFloat().coerceIn(0f, 1f) else 0f
    val at = drag?.let { it * length } ?: time

    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .takesFocus(first)
                .onFocusChanged {
                    focused = it.isFocused
                    actions.seekFocused(it.isFocused)
                }
                .then(if (tv) Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { actions.toggle() } else Modifier)
                .semantics(mergeDescendants = true) {
                    contentDescription = "نوار پیشرفت"
                    stateDescription = "${numbers.clock(time)} از ${numbers.clock(length)}"
                    if (length > 0) {
                        // Ten seconds a step.
                        progressBarRangeInfo = ProgressBarRangeInfo(time.toFloat(), 0f..length.toFloat(), (length / 10).toInt().minus(1).coerceAtLeast(0))
                        setProgress {
                            actions.seekTo(it.toDouble())
                            true
                        }
                    }
                }
                .fillMaxWidth()
                .height(28.dp)
                // A finger needs more than what is drawn. It reaches over its neighbours, and moves nothing.
                .requiredHeight(if (tv) 28.dp else 44.dp)
                .onSizeChanged { width = it.width }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        fun part(x: Float) = (x / size.width).coerceIn(0f, 1f)
                        val down = awaitFirstDown()
                        down.consume()
                        actions.scrubbing(true)
                        drag = part(down.position.x)
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.find { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                change.consume()
                                if (!change.pressed) {
                                    val total = decoder.duration.value
                                    if (total > 0) actions.seekTo(part(change.position.x) * total)
                                    break
                                }
                                drag = part(change.position.x)
                            }
                        } finally {
                            drag = null
                            actions.scrubbing(false)
                        }
                    }
                }
                .drawBehind {
                    val strong = tv && focused
                    val thick = (if (strong || tv && drag != null) 8 else if (drag != null) 6 else 4).dp.toPx()
                    val top = (size.height - thick) / 2
                    val round = CornerRadius((if (tv) 4 else 3).dp.toPx())
                    val whole = Path().apply { addRoundRect(RoundRect(0f, top, size.width, top + thick, round)) }
                    drawPath(whole, Color.White.copy(alpha = 0.22f))
                    val x = shown * size.width
                    clipPath(whole) { drawRect(accent, Offset(0f, top), Size(x, thick)) }
                    val radius = (if (strong) 11 else 8).dp.toPx()
                    drawCircle(Color.White, radius, Offset(x, size.height / 2))
                    drawCircle(accent, radius - (if (strong) 3 else 2).dp.toPx(), Offset(x, size.height / 2))
                },
        ) {
            drag?.takeIf { !tv }?.let { part ->
                Box(
                    Modifier.align(Alignment.BottomStart).offset { IntOffset((part * width).roundToInt() - 32.dp.roundToPx(), -30.dp.roundToPx()) }.width(64.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.background(Color(0xFF08080C).copy(alpha = 0.85f), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                        Txt(numbers.clock(part * length), size = 12f, weight = 700, color = Bright)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Txt(numbers.clock(at), size = 12f, weight = 600, color = Bright, line = 1.4f, direction = TextDirection.Ltr)
            Txt(if (length > 0) "\u2212${numbers.clock(maxOf(0.0, length - at))}" else "--:--", size = 12f, weight = 600, color = Dimmer, line = 1.4f, direction = TextDirection.Ltr)
        }
    }
}

/** Shows for a moment how far a double tap has jumped. */
@Composable
fun BoxScope.SkipFlash(forward: Boolean, seconds: Int) = Column(
    Modifier.align(if (forward) AbsoluteAlignment.CenterRight else AbsoluteAlignment.CenterLeft).fillMaxHeight().fillMaxWidth(0.35f).background(Color.White.copy(alpha = 0.08f)),
    Arrangement.Center,
    Alignment.CenterHorizontally,
) {
    Icon(if (forward) Icons.FORWARD else Icons.REWIND, 34, Bright)
    Txt("${format.num(seconds)} ثانیه", size = 13f, weight = 700, color = Bright)
}

/** The clock may run on by so many seconds after the decoder last told the time. */
private const val AHEAD = 1.5

/** The lines that are spoken now. They lie over the picture and under the buttons, and take no taps. `small`: in a small window. */
@Composable
fun BoxScope.SubtitleLines(cues: Cues, decoder: Decoder, shiftMs: Int, size: String, background: String, bottom: Dp, small: Boolean) {
    val time by decoder.time.collectAsState()
    val playing by decoder.playing.collectAsState()
    val rate by decoder.rate.collectAsState()
    val told = time - shiftMs / 1000.0
    val toldAt = remember(told) { SystemClock.elapsedRealtime() }
    // The decoder tells the time now and then, which is too rarely for a short line in a fast talk.
    var now by remember(cues, told) { mutableDoubleStateOf(told) }
    LaunchedEffect(cues, told, playing, rate) {
        if (!playing || rate <= 0) return@LaunchedEffect
        while (true) {
            val next = cues.nextChange(now) ?: break
            if (next - told > AHEAD) break
            delay(((next - now) / rate * 1000).toLong().coerceAtLeast(0) + 10)
            now = told + minOf((SystemClock.elapsedRealtime() - toldAt) / 1000.0 * rate, AHEAD)
        }
    }
    val lines = cues.at(now).flatMap { it.lines }
    if (lines.isEmpty()) return

    val scale = if (window.isTv) 1.35f else if (small) 0.6f else 1f
    fun scaled(value: Int) = (value * scale).roundToInt()
    val letters = scaled(when (size) { "sm" -> 14; "lg" -> 24; else -> 18 })
    val room = scaled(when (background) { "none" -> 0; "solid" -> 9; else -> 6 })
    val behind = when (background) { "none" -> Color.Transparent; "solid" -> Color(0xFF08080C).copy(alpha = 0.86f); else -> Color(0xFF08080C).copy(alpha = 0.55f) }
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = bottom)
            .widthIn(max = ((window.width - 2 * scaled(24)) * 0.92f).dp)
            .background(behind, RoundedCornerShape((room * 1.6f).roundToInt().dp))
            .padding(horizontal = (room * 2).dp, vertical = (room * 1.1f).roundToInt().dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (line in lines) Txt(line, size = letters.toFloat(), weight = 600, color = Color.White, line = if (size == "lg") 1.45f else 1.5f, align = TextAlign.Center, direction = TextDirection.Rtl)
    }
}
