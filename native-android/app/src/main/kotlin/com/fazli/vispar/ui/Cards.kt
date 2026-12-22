package com.fazli.vispar.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Library
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Progress
import com.fazli.vispar.core.isFavorite
import com.fazli.vispar.core.joinMeta
import com.fazli.vispar.core.keepPlace
import com.fazli.vispar.core.progressKey
import com.fazli.vispar.data.CatalogueError
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** What a card needs to know about its title. */
class TitleMarks(val favorite: Boolean, val progress: Float)

fun Library.marks(poster: Poster): TitleMarks {
    // Cards of series have no progress line; their episodes do.
    val seen = if (poster.type == ContentType.MOVIE) progress[progressKey(poster.type, poster.id)] else null
    return TitleMarks(isFavorite(poster.type, poster.id), if (seen != null && seen.duration > 0) (seen.position / seen.duration).toFloat() else 0f)
}

private val Veil = Cinema.scrim.copy(alpha = 0.75f)

@Composable
fun PosterCard(poster: Poster, width: Int, marks: TitleMarks, showRating: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier, showType: Boolean = false) {
    val serie = poster.type == ContentType.SERIE
    val meta = joinMeta(format.year(poster.year), poster.genres.firstOrNull()?.title)
    // On narrow cards the series tag fills the corner already.
    val bookmark = marks.favorite && !(showType && serie && width < 150)
    Focusable(
        onOpen,
        modifier.width(width.dp),
        ringRadius = Radius.poster,
        grow = true,
        // A link in the Expo app. Compose has no such role, and "button" would be wrong.
        role = null,
        label = joinMeta(poster.title, meta, if (marks.favorite) "در لیست من" else null),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Art(poster.image, poster.id, Modifier.size(width.dp, (width * 1.5).roundToInt().dp)) {
                if (showRating) ScorePill(poster.imdb, Modifier.align(Corners.score).padding(8.dp))
                Row(Modifier.align(Corners.tags).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (showType && serie) {
                        Box(Modifier.background(colors.accent, RoundedCornerShape(6.dp)).padding(horizontal = 7.dp)) {
                            Txt("سریال", size = 10f, weight = 800, color = colors.onAccent, line = 1.6f)
                        }
                    }
                    if (bookmark) {
                        Box(Modifier.size(22.dp).background(Veil, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.BOOKMARK_FILLED, 12, colors.accent) }
                    }
                }
                if (marks.progress > 0.02f) {
                    ProgressLine(marks.progress, Color.White.copy(alpha = 0.3f), Modifier.align(Alignment.BottomCenter).padding(8.dp).clip(RoundedCornerShape(2.dp)))
                }
            }
            Txt(poster.title, Modifier.fillMaxWidth(), size = 13f, weight = 600, maxLines = 1)
            if (meta.isNotEmpty()) Txt(meta, Modifier.fillMaxWidth(), size = 12f, color = colors.muted, line = 1.4f, maxLines = 1)
        }
    }
}

/** Fills from the left in both directions of writing, like every film's time. */
@Composable
fun ProgressLine(share: Float, track: Color, modifier: Modifier, height: Dp = 4.dp) {
    val accent = colors.accent
    Box(modifier.fillMaxWidth().height(height).background(track), contentAlignment = androidx.compose.ui.AbsoluteAlignment.CenterLeft) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).fillMaxHeight().background(accent))
    }
}

@Composable
fun ContinueCard(item: Progress, width: Int, onResume: () -> Unit, onRemove: (() -> Unit)?, modifier: Modifier = Modifier) {
    val share = if (item.duration > 0) (item.position / item.duration).toFloat() else 0f
    val left = maxOf(0.0, item.duration - item.position)
    val sub = item.episode?.let { "فصل ${format.num(it.seasonIndex + 1)} · قسمت ${format.num(it.episodeIndex + 1)}" }
        ?: "${format.num(ceil(left / 60).toInt())} دقیقه مانده"
    Box(Modifier.width(width.dp)) {
        Focusable(onResume, modifier.width(width.dp), ringRadius = 14.dp, grow = true, label = "ادامه‌ی ${item.poster.title}، $sub") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Art(
                    item.poster.cover.ifEmpty { item.poster.image },
                    item.poster.id,
                    Modifier.size(width.dp, (width * 0.5625).roundToInt().dp),
                    radius = 14.dp,
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(44.dp).background(Cinema.scrim.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.PLAY, 16, Cinema.onImage) }
                    Box(
                        Modifier.align(Corners.time).padding(start = 10.dp, end = 10.dp, bottom = 8.dp).background(Cinema.scrim.copy(alpha = 0.7f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp),
                    ) { Txt(format.clock(item.position), size = 11f, weight = 700, color = Cinema.onImage, line = 1.6f) }
                    ProgressLine(share, Color.White.copy(alpha = 0.25f), Modifier.align(Alignment.BottomCenter))
                }
                Column(Modifier.fillMaxWidth().padding(end = if (onRemove != null) 36.dp else 0.dp)) {
                    Txt(item.poster.title, Modifier.fillMaxWidth(), size = 13f, weight = 700, maxLines = 1)
                    Txt(sub, Modifier.fillMaxWidth(), size = 12f, color = colors.muted, maxLines = 1)
                }
            }
        }
        if (onRemove != null) {
            Box(Modifier.align(Alignment.BottomEnd).padding(bottom = 2.dp)) {
                Focusable(onRemove, Modifier.size(32.dp), ringRadius = 12.dp, label = "حذف ${item.poster.title} از ادامه‌ی تماشا", contentAlignment = Alignment.Center) {
                    Icon(Icons.CLOSE, 16, colors.muted)
                }
            }
        }
    }
}

/** A row at its beginning stays there when something new comes in front. A lazy row would keep the old first card in place. */
@Composable
private fun StayAtStart(list: LazyListState, first: String?) {
    val before = remember { arrayOf(first) }
    SideEffect {
        if (before[0] != first && list.firstVisibleItemIndex == 0) list.requestScrollToItem(0, list.firstVisibleItemScrollOffset)
        before[0] = first
    }
}

val Poster.key get() = "${type.key}-$id"

/** Fades and lifts its content in once. */
@Composable
fun FadeIn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val still = reducedMotion
    // Not again when the viewer comes back to the page.
    var seen by rememberSaveable { mutableStateOf(false) }
    val shown = remember { Animatable(if (still || seen) 1f else 0f) }
    LaunchedEffect(Unit) {
        seen = true
        shown.animateTo(1f, tween(420, easing = EaseOut))
    }
    Box(
        modifier.graphicsLayer {
            alpha = shown.value
            translationY = 14.dp.toPx() * (1 - shown.value)
        },
    ) { content() }
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, onSeeAll: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = window.gutter.dp).padding(bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, Modifier.semantics { heading() }, size = if (window.isTv) 22f else 18f, weight = 800)
            if (subtitle != null) Txt(subtitle, size = 12f, color = colors.muted)
        }
        if (onSeeAll != null && !window.isTv) {
            Row(
                Modifier.clickable(onClick = onSeeAll).semantics { contentDescription = "همه‌ی $title" }.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("همه", size = 13f, weight = 600, color = colors.text2)
                Icon(Icons.CHEVRON_LEFT, 16, colors.text2)
            }
        }
    }
}

@Composable
fun errorText(error: CatalogueError): String = when {
    error.timedOut -> "سرور پاسخ نداد. اتصال اینترنت را بررسی کنید."
    error.status != null -> "خطا در دریافت اطلاعات (کد ${error.status})"
    else -> "اتصال برقرار نشد. اینترنت را بررسی کنید و دوباره تلاش کنید."
}

/** `steady`: a row the catalogue adds to by itself, which must not move under a viewer who is inside it. */
@Composable
fun Rail(
    title: String,
    items: List<Poster>,
    card: @Composable (Poster, Modifier) -> Unit,
    claim: FocusClaim,
    subtitle: String? = null,
    loading: Boolean = false,
    error: CatalogueError? = null,
    onRetry: () -> Unit = {},
    onSeeAll: (() -> Unit)? = null,
    onEnd: () -> Unit = {},
    steady: Boolean = false,
) {
    if (!loading && error == null && items.isEmpty()) return
    val gap = if (window.isTv) 22.dp else 12.dp
    val gutter = window.gutter.dp
    // Two cards with one key would end the app.
    val titles = remember(items) { items.distinctBy { it.key } }
    FadeIn(Modifier.padding(top = 24.dp)) {
        Column {
            SectionHeader(title, subtitle, onSeeAll)
            when {
                items.isEmpty() && error != null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { ErrorState(errorText(error), onRetry, compact = true) }
                items.isEmpty() -> Row(Modifier.horizontalScroll(rememberScrollState(), enabled = false).padding(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(6) { Skeleton(Modifier.size(window.posterWidth.dp, (window.posterWidth * 1.5).dp), 14.dp) }
                }
                else -> {
                    val list = rememberLazyListState()
                    val scrolled by remember { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset * 2 > (list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: Int.MAX_VALUE) } }
                    var focused by remember { mutableStateOf(false) }
                    val inside = steady && (scrolled || window.isTv && focused)
                    val shown = remember { arrayOf(titles) }
                    val visible = remember(titles, inside) { keepPlace(shown[0], titles, inside).also { shown[0] = it } }
                    StayAtStart(list, visible.firstOrNull()?.key)
                    val atEnd by rememberUpdatedState(onEnd)
                    LaunchedEffect(list) {
                        snapshotFlow {
                            val info = list.layoutInfo
                            val last = info.visibleItemsInfo.lastOrNull()
                            // Less than 0.6 of the row's width is left after the last card on screen.
                            last != null && (info.totalItemsCount - 1 - last.index) * last.size < (info.viewportEndOffset - info.viewportStartOffset) * 0.6
                        }.distinctUntilChanged().filter { it }.collect { atEnd() }
                    }
                    LazyRow(
                        // Moving to the next card leaves this one first; only leaving the row counts.
                        Modifier.onFocusChanged { focused = it.hasFocus },
                        state = list,
                        contentPadding = PaddingValues(horizontal = gutter, vertical = if (window.isTv) 12.dp else 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                    ) {
                        items(visible, key = { it.key }) { poster -> card(poster, Modifier.claims(claim, "$title/${poster.key}")) }
                    }
                }
            }
        }
    }
}

@Composable
fun ContinueRail(items: List<Progress>, claim: FocusClaim, onResume: (Progress) -> Unit, onRemove: (Progress) -> Unit, onSeeAll: () -> Unit) {
    if (items.isEmpty()) return
    Column(Modifier.padding(top = 24.dp)) {
        SectionHeader("ادامه‌ی تماشا", onSeeAll = onSeeAll)
        val list = rememberLazyListState()
        StayAtStart(list, items.first().key)
        LazyRow(
            state = list,
            contentPadding = PaddingValues(horizontal = window.gutter.dp, vertical = if (window.isTv) 12.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (window.isTv) 22.dp else 12.dp),
        ) {
            items(items, key = { it.key }) { p -> ContinueCard(p, window.cardWidth, { onResume(p) }, if (window.isTv) null else ({ onRemove(p) }), Modifier.claims(claim, "continue/${p.key}")) }
        }
    }
}
