package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.Episode
import com.fazli.vispar.core.PlayContext
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Progress
import com.fazli.vispar.core.Source
import com.fazli.vispar.core.isStreamOnly
import com.fazli.vispar.core.joinMeta
import com.fazli.vispar.core.pickSource
import com.fazli.vispar.core.qualityLabel
import com.fazli.vispar.core.shortQuality
import com.fazli.vispar.core.sortSources
import java.util.Locale
import kotlin.math.roundToInt

@Composable
private fun SquareButton(icon: Icons, label: String, size: Dp, modifier: Modifier = Modifier, primary: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Focusable(
        onClick,
        modifier.size(size).then(if (primary) Modifier.background(colors.accent, shape) else Modifier.outline(colors.lineStrong, shape)),
        ringRadius = 12.dp,
        label = label,
        contentAlignment = Alignment.Center,
    ) { Icon(icon, if (icon == Icons.PLAY) 14 else 18, if (primary) colors.onAccent else colors.text) }
}

/** `sheet`: the remote starts here. One row for each file: its quality, "play", "play with…" and, where there is a file to keep, "download". */
@Composable
fun SourceList(sources: List<Source>, context: PlayContext, links: Links, claim: FocusClaim, sheet: Boolean = false, onDone: () -> Unit = {}) {
    val sorted = remember(sources) { sortSources(sources) }
    if (sorted.isEmpty()) {
        Txt("لینک پخشی برای این مورد ثبت نشده است.", Modifier.fillMaxWidth(), size = 13f, color = colors.muted)
        return
    }
    val tv = window.isTv
    // On the narrowest phones three buttons and the badge would leave almost nothing for the name.
    val tight = !tv && window.width < 400
    val button = if (tight) 40.dp else 44.dp
    // The one the app itself would pick, not just the highest quality.
    val best = remember(sorted) { pickSource(sorted) }
    val shape = RoundedCornerShape(18.dp)
    val line = colors.line
    Column(Modifier.fillMaxWidth().background(colors.surface, shape).outline(line, shape).padding(1.dp)) {
        sorted.forEachIndexed { i, source ->
            val recommended = source.url == best?.url
            val stream = isStreamOnly(source)
            val last = i == sorted.lastIndex
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind { if (!last) drawLine(line, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx()) }
                    .padding(horizontal = if (tight) 10.dp else 14.dp)
                    .padding(top = 12.dp, bottom = if (last) 12.dp else 13.dp),
                horizontalArrangement = Arrangement.spacedBy(if (tight) 6.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .widthIn(min = if (tight) 48.dp else 56.dp)
                        .height(32.dp)
                        .background(if (recommended) colors.accentSoft else colors.surface2, RoundedCornerShape(9.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Txt(shortQuality(source.quality).ifEmpty { "—" }, size = 12f, weight = 800, color = if (recommended) colors.accentText else colors.text2, line = 1.3f) }
                Column(Modifier.weight(1f)) {
                    Txt(qualityLabel(source.quality), Modifier.fillMaxWidth(), weight = 700, maxLines = 1)
                    Txt(
                        joinMeta(source.type.uppercase(Locale.ROOT), if (recommended) "پیشنهادی" else null, if (stream) "فقط پخش آنلاین" else null),
                        Modifier.fillMaxWidth(),
                        size = 12f,
                        color = colors.muted,
                    )
                }
                SquareButton(Icons.PLAY, "پخش ${source.quality}", button, Modifier.claims(claim, if (sheet && recommended) START else "file/$i"), primary = recommended) {
                    onDone()
                    links.play(source, context)
                }
                SquareButton(Icons.EXTERNAL, "پخش ${source.quality} با پلیر دیگر", button, Modifier.claims(claim, "file/$i/with")) {
                    onDone()
                    links.playWith(source, context, true)
                }
                if (!tv) {
                    if (stream) {
                        Box(Modifier.width(button))
                    } else {
                        SquareButton(Icons.DOWNLOAD, "دانلود ${source.quality}", button) {
                            onDone()
                            links.download(source, context.title, false)
                        }
                    }
                }
            }
        }
    }
}

/** The files of an episode: from below on phones, in the middle on wide windows and TVs. */
@Composable
fun QualitySheet(title: String, subtitle: String, sources: List<Source>, context: PlayContext, links: Links, onClose: () -> Unit) {
    val centered = window.isWide || window.isTv
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val claim = remember { FocusClaim() }
    SheetWindow(onClose, fade = centered, veil = 0.72f) {
        val shape = if (centered) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(if (centered) Alignment.Center else Alignment.BottomCenter)
                .then(if (centered) Modifier.width(560.dp) else Modifier.fillMaxWidth())
                .heightIn(max = (window.height * 0.88f).dp)
                .background(colors.surface, shape)
                // A tap beside a control must not reach the veil.
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp + if (centered) 0.dp else bottom),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!centered) SheetHandle(0.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(subtitle, Modifier.fillMaxWidth(), size = 12f, color = colors.text2)
                    Txt(title, Modifier.fillMaxWidth().semantics { heading() }, size = 18f, weight = 800)
                }
                CloseButton(onClose)
            }
            Txt("کیفیت یا برنامه‌ی پخش را انتخاب کنید", Modifier.fillMaxWidth(), size = 13f, weight = 700, color = colors.text2)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) { SourceList(sources, context, links, claim, sheet = true, onDone = onClose) }
        }
    }
}

/** An episode with its picture and how far it was watched, and beside it the way to its files. */
@Composable
fun EpisodeRow(show: Poster, episode: Episode, index: Int, progress: Progress?, current: Boolean, artWidth: Int, modifier: Modifier, play: Modifier, more: Modifier, onPlay: () -> Unit, onMore: () -> Unit) {
    val share = if (progress != null && progress.duration > 0) (progress.position / progress.duration).toFloat() else 0f
    val done = progress?.finished == true
    val number = format.num(index + 1)
    Row(
        modifier.background(colors.surface, RoundedCornerShape(16.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Focusable(onPlay, play.weight(1f), ringRadius = 12.dp, label = "پخش قسمت $number، ${episode.title}${if (done) "، دیده شده" else ""}") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Art(episode.image.ifEmpty { show.cover }, show.id + index, Modifier.size(artWidth.dp, (artWidth * 0.5735).roundToInt().dp), radius = 12.dp, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(34.dp).background(Cinema.scrim.copy(alpha = 0.65f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (done) Icons.CHECK else Icons.PLAY, if (done) 16 else 13, Cinema.onImage)
                    }
                    if (share > 0.02f) ProgressLine(share, Color.White.copy(alpha = 0.25f), Modifier.align(Alignment.BottomCenter), 3.dp)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Txt(
                        joinMeta("قسمت $number", if (done) "دیده شده" else if (current) "در حال تماشا" else null),
                        Modifier.fillMaxWidth(),
                        size = 12f,
                        weight = 700,
                        color = if (current) colors.accentText else colors.text2,
                    )
                    Txt(if (episode.title.isEmpty()) "قسمت $number" else format.num(episode.title), Modifier.fillMaxWidth(), weight = 700, maxLines = 1)
                    Txt(joinMeta(episode.duration?.let(format::num), episode.description), Modifier.fillMaxWidth(), size = 12f, color = colors.muted, maxLines = 2)
                }
            }
        }
        Focusable(onMore, more.size(40.dp), ringRadius = 12.dp, label = "کیفیت‌ها و دانلود قسمت $number", contentAlignment = Alignment.Center) { Icon(Icons.MORE, 20, colors.muted) }
    }
}

@Composable
fun GenreChips(genres: List<String>, claim: FocusClaim, onOpen: (String) -> Unit) {
    val shape = CircleShape
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (genre in genres) {
            // A link in the Expo app, like the cards.
            Focusable({ onOpen(genre) }, Modifier.claims(claim, "genre/$genre").outline(colors.line, shape), ringRadius = 999.dp, role = null, label = "ژانر $genre", padding = PaddingValues(horizontal = 13.dp, vertical = 5.dp)) {
                Txt(genre, size = 12f, color = colors.text2)
            }
        }
    }
}
