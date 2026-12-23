package com.fazli.vispar.ui

import android.content.res.ColorStateList
import android.widget.ProgressBar
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

object Radius {
    val poster = 14.dp
    val button = 16.dp
    val hero = 26.dp
}

@Composable
fun Txt(
    text: String,
    modifier: Modifier = Modifier,
    size: Float = 14f,
    weight: Int = 400,
    color: Color = colors.text,
    /** Line height as a multiple of the size. */
    line: Float = 1.6f,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Right,
    /** Bold words in front, in the colour of titles. */
    lead: String = "",
    direction: TextDirection = TextDirection.Content,
    underline: Boolean = false,
) {
    val lineHeight = (size * line).roundToInt().sp
    // Counted anew for other words and another width: a row that asks for the height first would keep the old one.
    val lines = remember(text, window.width) { intArrayOf(0) }
    // Compose adds room when a line is lower than the letters of the font can be. React Native does not.
    val exact = modifier.layout { words, limits ->
        val placed = words.measure(limits)
        val height = if (lines[0] == 0) placed.height else minOf(placed.height, lines[0] * ceil(lineHeight.toPx()).toInt()).coerceAtLeast(limits.minHeight)
        layout(placed.width, height) { placed.place(0, -(placed.height - height + 1) / 2) }
    }
    val style = letters(size, weight, color, align).copy(
        textDirection = direction,
        textDecoration = if (underline) TextDecoration.Underline else null,
        lineHeight = lineHeight,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
    val counted = { result: TextLayoutResult -> lines[0] = result.lineCount }
    if (lead.isEmpty()) {
        BasicText(text, exact, style, counted, TextOverflow.Ellipsis, maxLines = maxLines)
    } else {
        val whole = buildAnnotatedString {
            withStyle(SpanStyle(color = colors.text, fontWeight = FontWeight.Bold)) { append(lead) }
            append(text)
        }
        BasicText(whole, exact, style, counted, TextOverflow.Ellipsis, maxLines = maxLines)
    }
}

/** A border of 1 dp, in whole pixels rounded down like those of React Native. */
@Composable
fun Modifier.outline(color: Color, shape: Shape) = border(with(LocalDensity.current) { floor(1.dp.toPx()).coerceAtLeast(1f).toDp() }, color, shape)

/** The letters of texts and text fields. */
@Composable
fun letters(size: Float, weight: Int = 400, color: Color = colors.text, align: TextAlign = TextAlign.Right) = TextStyle(
    color = color,
    fontFamily = Arad,
    fontSize = wholePixels(size),
    fontWeight = FontWeight(weight),
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    textAlign = align,
    // A Latin title reads left to right and still lines up with the Persian around it.
    textDirection = TextDirection.Content,
)

/** React Native rounds the size of letters up to whole pixels; without that, lines come out narrower here. */
@Composable
private fun wholePixels(size: Float) = with(LocalDensity.current) { ceil(size.sp.toPx()).toSp() }

/** An on/off switch with the measures of the one of Android that the Expo app shows. */
@Composable
fun Toggle(on: Boolean, change: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val at by animateFloatAsState(if (on) 1f else -1f, tween(250), label = "switch")
    Box(
        modifier
            .size(47.dp, 27.dp)
            .toggleable(on, source, null, role = Role.Switch, onValueChange = change)
            .semantics { contentDescription = label }
            .then(if (focused) Modifier.border(2.dp, colors.accent, RoundedCornerShape(14.dp)) else Modifier),
        Alignment.Center,
    ) {
        Box(Modifier.size(23.5.dp, 14.dp).background(if (on) colors.accent else colors.surface2, CircleShape))
        Box(Modifier.align(BiasAlignment(at, 0f)).padding(horizontal = 3.75.dp).shadow(1.dp, CircleShape).size(20.dp).background(Color(0xFFFAFAFA), CircleShape))
    }
}

/**
 * Everything that can be pressed. The accent ring shows where the remote or the keyboard is; it is drawn
 * outside the control, so focus never moves the layout. `label` replaces the text inside for screen readers.
 */
@Composable
fun Focusable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    ring: Boolean = true,
    ringRadius: Dp = 16.dp,
    grow: Boolean = false,
    enabled: Boolean = true,
    role: Role? = Role.Button,
    label: String? = null,
    selected: Boolean? = null,
    padding: PaddingValues = PaddingValues(),
    contentAlignment: Alignment = Alignment.TopStart,
    /** A thick border of the control itself: the ring lies on it instead of around it. */
    border: Dp = 0.dp,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val accent = colors.accent
    val scale = if (focused && grow) 1.06f else 1f
    Box(
        Modifier
            .zIndex(if (focused && grow) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (pressed) 0.8f else 1f
            }
            .drawWithContent {
                drawContent()
                if (focused && ring) {
                    // 3 dp wide, its outer edge 4 dp outside the control.
                    val out = (2.5.dp - border).toPx()
                    drawRoundRect(
                        accent,
                        topLeft = Offset(-out, -out),
                        size = Size(size.width + 2 * out, size.height + 2 * out),
                        cornerRadius = CornerRadius((ringRadius + 2.5.dp).toPx()),
                        style = Stroke(3.dp.toPx()),
                    )
                }
            }
            .then(modifier)
            .onFocusChanged { focused = it.isFocused }
            .then(if (selected == null) Modifier else Modifier.semantics { this.selected = selected })
            .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label })
            .clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
            .padding(padding),
        contentAlignment = contentAlignment,
    ) {
        if (label == null) content(focused) else Box(Modifier.clearAndSetSemantics { }, contentAlignment) { content(focused) }
    }
}

enum class ButtonLook { PRIMARY, GHOST, SURFACE, ON_IMAGE }

@Composable
fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: Icons? = null,
    look: ButtonLook = ButtonLook.PRIMARY,
    large: Boolean = false,
    padding: Dp = 18.dp,
    enabled: Boolean = true,
    /** Shows a wheel and does nothing, but keeps the remote. */
    busy: Boolean = false,
    label: String? = null,
) {
    val (bg, fg, border) = when (look) {
        ButtonLook.PRIMARY -> Triple(colors.accent, colors.onAccent, null)
        ButtonLook.GHOST -> Triple(Color.Transparent, colors.text, colors.lineStrong)
        ButtonLook.SURFACE -> Triple(colors.surface, colors.text, colors.lineStrong)
        ButtonLook.ON_IMAGE -> Triple(Color.White.copy(alpha = 0.1f), Cinema.onImage, Color.White.copy(alpha = 0.18f))
    }
    val height = if (large) 54.dp else 48.dp
    val shape = RoundedCornerShape(Radius.button)
    Focusable(
        { if (!busy) onClick() },
        modifier
            .alpha(if (enabled) 1f else 0.5f)
            .height(height)
            .defaultMinSize(minWidth = height)
            .background(bg, shape)
            .then(if (border == null) Modifier else Modifier.outline(border, shape))
            .then(if (busy) Modifier.semantics { disabled() } else Modifier),
        // A border takes room beside the content.
        padding = PaddingValues(horizontal = if (text == null) 0.dp else if (border == null) padding else padding + 1.dp),
        ringRadius = Radius.button,
        enabled = enabled,
        label = label ?: text.takeIf { busy },
        contentAlignment = Alignment.Center,
    ) {
        if (busy) Wheel(fg) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Icon(icon, if (icon == Icons.PLAY) 16 else 20, fg)
            if (text != null) Txt(text, Modifier.weight(1f, fill = false), if (large) 16f else 15f, 800, fg, 1.3f, 1)
        }
    }
}

@Composable
fun Chip(text: String, onClick: () -> Unit, selected: Boolean = false, role: Role = Role.Button, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Focusable(
        onClick,
        modifier
            .height(36.dp)
            .background(if (selected) colors.chipActiveBg else colors.surface, shape)
            .then(if (selected) Modifier else Modifier.outline(colors.line, shape)),
        padding = PaddingValues(horizontal = if (selected) 16.dp else 17.dp),
        ringRadius = 18.dp,
        role = role,
        // A screen reader would call every other button "not selected".
        selected = if (selected || role == Role.Tab) selected else null,
        contentAlignment = Alignment.Center,
    ) {
        Txt(text, size = 13f, weight = if (selected) 700 else 600, color = if (selected) colors.chipActiveText else colors.text2, line = 1.4f)
    }
}

/** A picture from the network over a tint, so that a missing one still looks intended. */
@Composable
fun Art(url: String, seed: Long, modifier: Modifier = Modifier, radius: Dp = Radius.poster, contentAlignment: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit = {}) {
    val (a, b) = posterTint(seed)
    Box(
        modifier.clip(RoundedCornerShape(radius)).drawWithContent {
            drawRect(Brush.linearGradient(listOf(a, b), Offset(size.width * 0.2f, 0f), Offset(size.width * 0.8f, size.height)))
            drawContent()
        },
        contentAlignment = contentAlignment,
    ) {
        if (url.isNotEmpty()) AsyncImage(url, contentDescription = null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        content()
    }
}

@Composable
fun ImdbBadge(score: Double, large: Boolean = false) {
    val s = format.score(score)
    if (s.isEmpty()) return
    // Two texts: Android measures Latin letters beside Persian digits too narrow at some sizes and breaks the line.
    Row(
        Modifier
            .background(colors.imdb, RoundedCornerShape(6.dp))
            .padding(horizontal = if (large) 8.dp else 7.dp, vertical = 2.dp)
            .clearAndSetSemantics { contentDescription = "امتیاز IMDb $s" },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        for (part in listOf(s, "IMDb")) Txt(part, size = if (large) 12f else 11f, weight = 800, color = colors.onImdb, line = 1.5f)
    }
}

@Composable
fun ScorePill(score: Double, modifier: Modifier = Modifier) {
    val s = format.score(score)
    if (s.isEmpty()) return
    Row(
        modifier.background(Cinema.scrim.copy(alpha = 0.75f), CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.STAR, 11, colors.accent)
        Txt(s, size = 11f, weight = 700, color = Cinema.onImage, line = 1.5f)
    }
}

@Composable
fun Tag(text: String) = Box(Modifier.background(Color(0xFFF2B544).copy(alpha = 0.18f), CircleShape).padding(horizontal = 10.dp, vertical = 3.dp)) {
    Txt(text, size = 12f, weight = 700, color = colors.accent, line = 1.5f)
}

@Composable
fun Skeleton(modifier: Modifier, radius: Dp) {
    // Read only while drawing: a page full of these would otherwise be composed again with every frame.
    val pulse = if (reducedMotion) null else rememberInfiniteTransition(label = "loading").animateFloat(0.5f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "loading")
    Box(modifier.graphicsLayer { alpha = pulse?.value ?: 1f }.background(colors.surface2, RoundedCornerShape(radius)))
}

@Composable
fun ErrorState(message: String, onRetry: (() -> Unit)?, compact: Boolean = false, retrying: Boolean = false) {
    Column(
        Modifier.padding(if (compact) 16.dp else 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.ALERT, if (compact) 24 else 36, colors.muted)
        Txt(message, color = colors.text2, align = TextAlign.Center)
        if (onRetry != null) Button(onRetry, text = "تلاش دوباره", icon = Icons.REFRESH, look = ButtonLook.SURFACE, busy = retrying)
    }
}

@Composable
fun EmptyState(title: String, body: String? = null, content: (@Composable () -> Unit)? = null) {
    Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Txt(title, size = 16f, weight = 700, align = TextAlign.Center)
        if (body != null) Txt(body, size = 13f, color = colors.muted, align = TextAlign.Center)
        if (content != null) Box(Modifier.padding(top = 10.dp)) { content() }
    }
}

/** Something is on its way: the wheel of Android itself, as in the Expo app. */
@Composable
fun Wheel(color: Color, modifier: Modifier = Modifier, large: Boolean = false) = AndroidView(
    factory = { ProgressBar(it, null, if (large) android.R.attr.progressBarStyleLarge else android.R.attr.progressBarStyle).apply { isIndeterminate = true } },
    modifier = modifier.size(if (large) 36.dp else 20.dp),
    update = { it.indeterminateTintList = ColorStateList.valueOf(color.toArgb()) },
)

/** A V that holds a play button. `onDark` keeps the light triangle whatever the theme. */
@Composable
fun LogoMark(size: Int, onDark: Boolean = false) {
    val play = if (onDark || colors.dark) Color(0xFFF7F3EA) else Color(0xFF16141C)
    Box(
        Modifier.size(size.dp).drawSmooth {
            val u = this.size.width / 100f
            val v = Path().apply {
                moveTo(24 * u, 27 * u)
                lineTo(50 * u, 73 * u)
                lineTo(76 * u, 27 * u)
            }
            // The gradient runs over the box of the V itself.
            val gold = Brush.linearGradient(
                0f to Color(0xFFFFE0A0), 0.5f to Color(0xFFF2B544), 1f to Color(0xFFDB8520),
                start = Offset((24 + 52 * 0.15f) * u, (27 + 46 * 0.1f) * u),
                end = Offset((24 + 52 * 0.85f) * u, (27 + 46 * 0.95f) * u),
            )
            drawPath(v, gold, style = Stroke(11 * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val triangle = Path().apply {
                moveTo(43.5f * u, 31 * u)
                lineTo(43.5f * u, 47 * u)
                lineTo(57 * u, 39 * u)
                close()
            }
            drawPath(triangle, play)
            drawPath(triangle, play, style = Stroke(3.2f * u, join = StrokeJoin.Round))
        },
    )
}

@Composable
fun Logo(size: Int = 30) = Row(
    Modifier.clearAndSetSemantics { contentDescription = "ویسپار" },
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    LogoMark(size)
    Txt("ویسپار", size = size * 0.75f, weight = 800, line = 1.2f)
}

/** `Easing.out(Easing.cubic)` of the Expo app. */
val EaseOut = Easing { 1 - (1 - it) * (1 - it) * (1 - it) }

/**
 * Corners of a poster. React Native swaps left and right in a right-to-left app on Android, so these are
 * read from pictures of the running app, not from its code.
 */
object Corners {
    val score = Alignment.TopStart
    val tags = Alignment.TopEnd
    val time = Alignment.BottomStart
}

/** Buttons beside each other on as many lines as they need. Those that `grow`, by their place, share what is left of their line (`flexGrow`). */
@Composable
fun WrapRow(modifier: Modifier, grow: (Int) -> Boolean, content: @Composable () -> Unit) = Layout(content, modifier) { children, limits ->
    val gap = 10.dp.roundToPx()
    val widths = children.map { minOf(it.maxIntrinsicWidth(Constraints.Infinity), limits.maxWidth) }.toMutableList()
    val lines = mutableListOf(mutableListOf<Int>())
    var used = 0
    widths.forEachIndexed { i, width ->
        if (lines.last().isNotEmpty() && used + gap + width > limits.maxWidth) {
            lines += mutableListOf<Int>()
            used = 0
        }
        used += width + if (lines.last().isEmpty()) 0 else gap
        lines.last() += i
    }
    for (line in lines) {
        val growing = line.filter(grow)
        val left = limits.maxWidth - line.sumOf { widths[it] } - gap * (line.size - 1)
        growing.forEachIndexed { n, i -> widths[i] += left * (n + 1) / growing.size - left * n / growing.size }
    }
    val placed = children.mapIndexed { i, child -> child.measure(Constraints(minWidth = widths[i], maxWidth = widths[i])) }
    val heights = lines.map { line -> line.maxOfOrNull { placed[it].height } ?: 0 }
    layout(limits.maxWidth, heights.sum() + gap * (lines.size - 1)) {
        var y = 0
        lines.forEachIndexed { n, line ->
            var x = 0
            for (i in line) {
                placed[i].placeRelative(x, y)
                x += placed[i].width + gap
            }
            y += heights[n] + gap
        }
    }
}
