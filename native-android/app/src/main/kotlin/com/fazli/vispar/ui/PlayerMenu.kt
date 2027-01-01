package com.fazli.vispar.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.Decoder
import com.fazli.vispar.core.EngineTrack
import com.fazli.vispar.core.SUBTITLE_LIFTS
import com.fazli.vispar.core.Settings
import com.fazli.vispar.core.Sleep
import com.fazli.vispar.core.Source
import com.fazli.vispar.core.SubtitleStatus
import com.fazli.vispar.core.SubtitleTrack
import com.fazli.vispar.core.SubtitleView
import com.fazli.vispar.core.hasBurntSubtitle
import com.fazli.vispar.core.isStreamOnly
import com.fazli.vispar.core.joinMeta
import com.fazli.vispar.core.lift
import com.fazli.vispar.core.qualityLabel
import com.fazli.vispar.core.stepLift
import java.util.Locale
import kotlin.math.abs

enum class PlayerMenu(val title: String) {
    MORE("گزینه‌های پخش"),
    QUALITY("کیفیت تصویر"),
    SUBTITLES("زیرنویس"),
    SPEED("سرعت پخش"),
    LOOK("ظاهر زیرنویس"),
    SLEEP("تایمر خواب"),
}

private val Quiet = Color(0xFFA7A3B3)
private val Speeds = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
private val Sizes = listOf("sm" to "کوچک", "md" to "معمولی", "lg" to "بزرگ")
private val Backgrounds = listOf("none" to "بدون", "soft" to "نیمه‌شفاف", "solid" to "تیره")
private val Fits = listOf("contain" to "اصلی", "cover" to "پر کردن", "fill" to "کشیده")

@Composable
private fun Heading(text: String) = Txt(text, Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp).semantics { heading() }, 12f, 700, Quiet)

/** `first`: the remote starts here. */
@Composable
private fun MenuRow(label: String, onClick: () -> Unit, sub: String? = null, selected: Boolean = false, first: Boolean = false) = Focusable(
    onClick,
    // Once, when the menu opens: a list that grows must not take the remote away from where it is.
    (if (first) Modifier.takesFocus() else Modifier)
        .fillMaxWidth()
        .heightIn(min = 48.dp)
        .background(if (selected) Color.White.copy(alpha = 0.1f) else Color.Transparent, RoundedCornerShape(12.dp)),
    ringRadius = 12.dp,
    selected = selected,
    padding = PaddingValues(horizontal = 14.dp),
    contentAlignment = Alignment.CenterStart,
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(label, Modifier.fillMaxWidth(), weight = if (selected) 800 else 600, color = Color(0xFFF4F1EA))
            if (!sub.isNullOrEmpty()) Txt(sub, Modifier.fillMaxWidth(), 12f, color = Quiet)
        }
        if (selected) Icon(Icons.CHECK, 18, colors.accent)
    }
}

/** A menu over the picture. */
@Composable
fun MenuPanel(menu: PlayerMenu, sizes: PlayerSizes, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val close by rememberUpdatedState(onClose)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.48f)).pointerInput(Unit) { detectTapGestures { close() } }) {
        val shape = RoundedCornerShape(22.dp)
        val room = sizes.height.dp - sizes.top - sizes.bottom
        Column(
            Modifier
                .align(if (sizes.compact) Alignment.BottomCenter else Alignment.BottomStart)
                .padding(start = sizes.side, end = sizes.side, bottom = sizes.bottom)
                .width(minOf(if (sizes.tv) 460.dp else 380.dp, sizes.width.dp - sizes.side * 2))
                .heightIn(max = minOf(if (sizes.tv) 600.dp else 510.dp, room))
                .background(Color(0xFF14161E), shape)
                .outline(Color.White.copy(alpha = 0.16f), shape)
                .pointerInput(Unit) { detectTapGestures { } }
                .padding(11.dp),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind { drawLine(Color(0xFF30323B), Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx()) }
                    .padding(start = 8.dp, end = 8.dp, bottom = 9.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Box(Modifier.size(4.dp, 20.dp).background(colors.accent, RoundedCornerShape(2.dp)))
                Txt(menu.title, Modifier.weight(1f).semantics { heading() }, if (sizes.tv) 22f else 17f, 800, Color.White)
                RoundButton(Icons.CLOSE, "بستن منو", onClose, 44, 20)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(vertical = 6.dp), content = content)
        }
    }
}

@Composable
fun SpeedRows(decoder: Decoder, onPick: (Double) -> Unit) {
    val rate by decoder.rate.collectAsState()
    val now = Speeds.indexOfFirst { abs(it - rate) < 0.01 }
    Speeds.forEachIndexed { i, speed ->
        MenuRow(if (speed == 1.0) "عادی" else format.num("${speedText(speed)}x"), { onPick(speed) }, selected = i == now, first = i == maxOf(now, 0))
    }
}

@Composable
fun QualityRows(sources: List<Source>, current: Source?, onPick: (Source) -> Unit) {
    val now = sources.indexOfFirst { it.url == current?.url }
    sources.forEachIndexed { i, s ->
        MenuRow(
            s.quality.ifEmpty { qualityLabel(s.quality) },
            { onPick(s) },
            joinMeta(qualityLabel(s.quality), s.type.uppercase(Locale.ROOT), if (isStreamOnly(s)) "پخش آنلاین" else null),
            selected = i == now,
            first = i == maxOf(now, 0),
        )
    }
}

class SubtitleActions(
    val off: () -> Unit,
    val select: (SubtitleTrack) -> Unit,
    val on: () -> Unit,
    val paste: () -> Unit,
    /** To so many milliseconds. */
    val shift: (Int) -> Unit,
    val lift: (Int) -> Unit,
    val look: () -> Unit,
    val close: () -> Unit,
)

@Composable
fun SubtitleRows(subtitles: SubtitleView, source: Source?, settings: Settings, act: SubtitleActions) {
    val numbers = format
    val burnt = source != null && hasBurntSubtitle(source)
    val status = subtitles.status
    // Tracks can be found while the menu is open.
    val start = remember { subtitles.active?.takeIf { active -> subtitles.tracks.any { it.id == active } } }
    MenuRow("خاموش", act.off, selected = !subtitles.on, first = start == null)
    for (track in subtitles.tracks) {
        val shown = track.id == subtitles.active
        MenuRow(track.title, { act.select(track) }, if (burnt) "زیرنویس داخل تصویر" else "زیرنویس داخلی فایل", shown, first = track.id == start)
    }
    if (status == SubtitleStatus.DISABLED && source != null && !burnt) MenuRow("روشن کردن زیرنویس", act.on, "دوباره دنبال فایل زیرنویس می‌گردد")
    if (subtitles.tracks.isEmpty() && !subtitles.on && status != SubtitleStatus.DISABLED) {
        if (status == SubtitleStatus.IDLE || status == SubtitleStatus.LOADING) {
            MenuRow("در حال پیدا کردن زیرنویس…", act.close, "زیرنویس داخل فایل یا کنار آن")
        } else {
            MenuRow("زیرنویسی پیدا نشد", act.close, "لینک فایل \u200E.srt یا \u200E.vtt را کپی کنید و «چسباندن لینک زیرنویس» را بزنید")
        }
    }
    MenuRow("چسباندن لینک زیرنویس", act.paste, "لینک \u200E.srt یا \u200E.vtt از کلیپ‌بورد")
    MenuRow("زیرنویس زودتر · ۰٫۵ ثانیه", { act.shift(subtitles.shiftMs - 500) }, "فاصله‌ی فعلی: ${numbers.num(String.format(Locale.US, "%.1f", subtitles.shiftMs / 1000.0))} ثانیه")
    MenuRow("زیرنویس دیرتر · ۰٫۵ ثانیه", { act.shift(subtitles.shiftMs + 500) })
    // The menu stays open, to see what it does.
    MenuRow("زیرنویس بالاتر", { act.lift(stepLift(settings.subtitleLift, 1)) }, "ارتفاع فعلی: ${numbers.lift(settings.subtitleLift)}")
    MenuRow("زیرنویس پایین‌تر", { act.lift(stepLift(settings.subtitleLift, -1)) })
    val look = joinMeta(
        Sizes.find { it.first == settings.subtitleSize }?.second,
        Backgrounds.find { it.first == settings.subtitleBackground }?.second,
        "ارتفاع ${numbers.lift(settings.subtitleLift)}",
    )
    MenuRow("ظاهر زیرنویس", act.look, look)
}

@Composable
fun LookRows(settings: Settings, change: ((Settings) -> Settings) -> Unit, back: () -> Unit) {
    MenuRow("بازگشت به زیرنویس", back)
    Heading("اندازه")
    for ((key, label) in Sizes) MenuRow(label, { change { it.copy(subtitleSize = key) } }, selected = settings.subtitleSize == key, first = settings.subtitleSize == key)
    Heading("پس‌زمینه")
    for ((key, label) in Backgrounds) MenuRow(label, { change { it.copy(subtitleBackground = key) } }, selected = settings.subtitleBackground == key)
    Heading("ارتفاع")
    for (lift in SUBTITLE_LIFTS) MenuRow(format.lift(lift), { change { it.copy(subtitleLift = lift) } }, selected = settings.subtitleLift == lift)
}

@Composable
fun SleepRows(sleep: Sleep, series: Boolean, onPick: (Sleep) -> Unit) {
    val numbers = format
    MenuRow("خاموش", { onPick(Sleep.Off) }, selected = sleep == Sleep.Off, first = sleep == Sleep.Off)
    // First, for it would be out of sight on a phone held sideways.
    MenuRow(sleepText(Sleep.AtEnd, series), { onPick(Sleep.AtEnd) }, if (series) "قسمت بعد خودش شروع نمی‌شود" else null, sleep == Sleep.AtEnd, first = sleep == Sleep.AtEnd)
    for (minutes in Sleep.CHOICES) {
        val on = (sleep as? Sleep.After)?.minutes == minutes
        MenuRow("${numbers.num(minutes)} دقیقه", { onPick(Sleep.after(minutes, SystemClock.elapsedRealtime())) }, if (on) sleepText(sleep, series) else null, on, first = on)
    }
}

@Composable
private fun sleepText(sleep: Sleep, series: Boolean): String = when (sleep) {
    Sleep.Off -> "خاموش"
    Sleep.AtEnd -> if (series) "پایان این قسمت" else "پایان این فیلم"
    is Sleep.After -> "تا ${format.num(sleep.left(SystemClock.elapsedRealtime()))} دقیقه‌ی دیگر"
}

class MoreActions(
    val fit: (String) -> Unit,
    val audio: (EngineTrack) -> Unit,
    val sleep: () -> Unit,
    /** Null on a device that does not know it. */
    val shrink: (() -> Unit)?,
    val otherPlayer: () -> Unit,
    val download: () -> Unit,
    val copyLink: () -> Unit,
)

@Composable
fun MoreRows(decoder: Decoder, source: Source?, fit: String, sleep: Sleep, series: Boolean, act: MoreActions) {
    val audio by decoder.audio.collectAsState()
    val now = Fits.indexOfFirst { it.first == fit }.coerceAtLeast(0)
    MenuRow("نمای تصویر: ${Fits[now].second}", { act.fit(Fits[(now + 1) % Fits.size].first) }, "جا شدن، پر کردن صفحه یا کشیدن", first = true)
    if (audio.size > 1) {
        Heading("زبان صدا")
        for (track in audio) MenuRow(track.name, { act.audio(track) }, track.language, track.selected)
    }
    if (audio.size > 1) Heading("پخش")
    MenuRow("تایمر خواب", act.sleep, sleepText(sleep, series))
    if (act.shrink != null) MenuRow("پنجره‌ی کوچک", act.shrink, "روی برنامه‌های دیگر پخش می‌شود")
    if (source == null) return
    MenuRow("پخش با پلیر دیگر", act.otherPlayer, "VLC، MX Player و…")
    if (!isStreamOnly(source) && !window.isTv) MenuRow("دانلود این کیفیت", act.download, "با دانلودر دلخواه")
    MenuRow("کپی لینک", act.copyLink)
}
