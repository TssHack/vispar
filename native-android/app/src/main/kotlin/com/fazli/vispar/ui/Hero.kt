package com.fazli.vispar.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Slides
import com.fazli.vispar.core.heroHeight
import com.fazli.vispar.core.joinMeta
import com.fazli.vispar.core.keepSlide
import com.fazli.vispar.core.parseDescription
import com.fazli.vispar.core.toSlide
import com.fazli.vispar.core.tvHeroTitleSize
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AUTO_MS = 7000L

private val Poster.slide get() = "${type.key}-$id"

/** The first `growing` children share what is left of the width equally, on top of their own (`flexGrow`, not `weight`). */
@Composable
private fun GrowRow(modifier: Modifier, growing: Int, content: @Composable () -> Unit) = Layout(content, modifier) { children, limits ->
    val gap = 10.dp.roundToPx()
    val own = children.map { it.maxIntrinsicWidth(limits.maxHeight) }
    val left = limits.maxWidth - own.sum() - gap * (children.size - 1)
    val placed = children.mapIndexed { i, child ->
        val width = (own[i] + if (i < growing) left / growing else 0).coerceAtLeast(0)
        child.measure(limits.copy(minWidth = width, maxWidth = width, minHeight = 0))
    }
    layout(placed.sumOf { it.width } + gap * (placed.size - 1), placed.maxOf { it.height }) {
        var x = 0
        for (p in placed) {
            p.placeRelative(x, 0)
            x += p.width + gap
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Slide(poster: Poster, favorite: Boolean, first: FocusRequester?, onPlay: () -> Unit, onOpen: () -> Unit, onFavorite: () -> Unit) {
    val big = window.isWide || window.isTv
    // A TV of 540 dp: tighter, with one line of the story, to fit the lower slider.
    val low = window.isTv && window.height < 640
    val story = remember(poster) { parseDescription(poster.description).synopsis }
    val meta = joinMeta(format.year(poster.year), poster.genres.take(2).joinToString("، ") { it.title }, poster.duration?.let(format::num))
    Column(
        Modifier
            .then(if (big) Modifier.widthIn(max = 640.dp) else Modifier)
            .fillMaxWidth()
            .padding(start = if (low) 28.dp else if (big) 48.dp else 20.dp, end = if (low) 28.dp else if (big) 48.dp else 20.dp, top = if (low) 28.dp else if (big) 48.dp else 20.dp, bottom = if (low) 32.dp else if (big) 56.dp else 36.dp),
        verticalArrangement = Arrangement.spacedBy(if (low) 8.dp else 10.dp),
    ) {
        Tag(if (poster.type == ContentType.SERIE) "سریال جدید" else "تازه اضافه شده")
        Txt(poster.title, Modifier.fillMaxWidth(), size = if (window.isTv) tvHeroTitleSize(window.height).toFloat() else if (window.isWide) 60f else 32f, weight = 800, color = Cinema.onImage, line = 1.15f, maxLines = 2)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            ImdbBadge(poster.imdb)
            if (meta.isNotEmpty()) Txt(meta, size = if (big) 15f else 13f, color = Cinema.onImage2)
        }
        if (big && story.isNotEmpty()) Txt(story, Modifier.fillMaxWidth(), size = if (window.isTv) 17f else 16f, color = Cinema.onImage2, line = 1.8f, maxLines = if (low) 1 else 2)
        GrowRow(Modifier.padding(top = 6.dp), growing = if (big) 0 else 2) {
            Button(onPlay, if (first == null) Modifier else Modifier.focusRequester(first), text = "پخش", icon = Icons.PLAY, large = true, padding = if (big) 30.dp else 18.dp)
            Button(onOpen, text = "جزئیات", look = ButtonLook.ON_IMAGE, large = true)
            Button(onFavorite, icon = if (favorite) Icons.BOOKMARK_FILLED else Icons.BOOKMARK, look = ButtonLook.ON_IMAGE, large = true, label = if (favorite) "حذف از لیست من" else "افزودن به لیست من")
        }
    }
}

/** Lives as long as the window: the remote starts on the slider once, and later stays where the viewer put it. */
class FocusClaim {
    var done = false
}

/** The slider: moves on by itself unless motion is reduced, can be swiped, and has dots. */
@Composable
fun Hero(latest: List<Poster>, loading: Boolean, auto: Boolean, claim: FocusClaim, isFavorite: (Poster) -> Boolean, onPlay: (Poster) -> Unit, onOpen: (Poster) -> Unit, onFavorite: (Poster) -> Unit) {
    val gutter = if (window.isTv) 0.dp else window.gutter.dp
    val radius = if (window.isTv) 0.dp else Radius.hero
    val height = heroHeight(window).dp
    // The slide on screen is still there when the viewer comes back to the page.
    var last by rememberSaveable { mutableStateOf("") }
    var slides by remember { mutableStateOf(Slides(latest, maxOf(0, latest.indexOfFirst { it.slide == last }), latest)) }
    var together by remember { mutableStateOf(loading) }
    if (slides.latest !== latest || together != loading) {
        // Until the films are in, the slides are still being put together and none of them was chosen.
        slides = if (together) Slides(latest, minOf(slides.index, maxOf(0, latest.lastIndex)), latest) else keepSlide(slides, latest)
        together = loading
    }
    val count = slides.items.size
    if (count == 0) {
        if (loading) Skeleton(Modifier.padding(horizontal = gutter).fillMaxWidth().height(height), radius)
        return
    }

    val still = reducedMotion
    val fade = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    val go by rememberUpdatedState { next: Int ->
        val n = Math.floorMod(next, slides.items.size)
        scope.launch {
            if (!still) fade.animateTo(0f, tween(160))
            slides = toSlide(slides, n)
            if (still) fade.snapTo(1f) else fade.animateTo(1f, tween(260))
        }
        Unit
    }
    val moves = count > 1 && !still && !window.isTv && auto
    LaunchedEffect(moves, slides.index) {
        if (moves) {
            delay(AUTO_MS)
            go(slides.index + 1)
        }
    }

    val poster = slides.items[slides.index.coerceIn(0, count - 1)]
    SideEffect { last = poster.slide }
    val first = remember { FocusRequester() }
    if (window.isTv && !claim.done) {
        LaunchedEffect(Unit) {
            runCatching { first.requestFocus() }
            claim.done = true
        }
    }
    Box(
        Modifier.padding(horizontal = gutter).pointerInput(Unit) {
            var moved = 0f
            detectHorizontalDragGestures(
                onDragStart = { moved = 0f },
                // Persian reads to the left: swiping left brings the next slide.
                onDragEnd = { if (moved < -40.dp.toPx()) go(slides.index + 1) else if (moved > 40.dp.toPx()) go(slides.index - 1) },
            ) { _, x -> moved += x }
        },
    ) {
        Art(
            poster.cover.ifEmpty { poster.image },
            poster.id,
            Modifier.fillMaxWidth().height(height).graphicsLayer { alpha = fade.value },
            radius,
            contentAlignment = Alignment.BottomStart,
        ) {
            val big = window.isWide || window.isTv
            Box(
                Modifier.matchParentSize().drawBehind {
                    drawRect(Brush.verticalGradient(0.25f to Cinema.scrim.copy(alpha = 0f), 0.6f to Cinema.scrim.copy(alpha = 0.55f), 1f to Cinema.scrim))
                    if (big) drawRect(Brush.linearGradient(listOf(Cinema.scrim.copy(alpha = 0.9f), Cinema.scrim.copy(alpha = 0f)), Offset(size.width, 0f), Offset(size.width * 0.35f, 0f)))
                },
            )
            Slide(poster, isFavorite(poster), first.takeIf { window.isTv }, { onPlay(poster) }, { onOpen(poster) }, { onFavorite(poster) })
        }
        if (count > 1) {
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                slides.items.forEachIndexed { i, p ->
                    Focusable(
                        { go(i) },
                        ringRadius = 6.dp,
                        role = Role.Tab,
                        selected = i == slides.index,
                        label = "اسلاید ${format.num(i + 1)}: ${p.title}",
                        padding = PaddingValues(horizontal = 2.dp, vertical = 8.dp),
                    ) { focused ->
                        val on = i == slides.index || focused
                        Box(Modifier.size(if (on) 22.dp else 7.dp, 7.dp).background(if (on) colors.accent else Color.White.copy(alpha = 0.35f), RoundedCornerShape(4.dp)))
                    }
                }
            }
        }
    }
}
