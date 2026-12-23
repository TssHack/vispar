package com.fazli.vispar.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.BuildConfig
import com.fazli.vispar.Check
import com.fazli.vispar.Outside
import com.fazli.vispar.REPOSITORY
import com.fazli.vispar.Updates
import com.fazli.vispar.Kind
import com.fazli.vispar.VisparApp
import com.fazli.vispar.copy
import com.fazli.vispar.core.AppKind
import com.fazli.vispar.core.BackupProblem
import com.fazli.vispar.core.BackupResult
import com.fazli.vispar.core.HomeSections
import com.fazli.vispar.core.SUBTITLE_LIFTS
import com.fazli.vispar.core.Settings
import com.fazli.vispar.core.appsFor
import com.fazli.vispar.core.buildBackup
import com.fazli.vispar.core.mergeLibrary
import com.fazli.vispar.core.parseBackup
import com.fazli.vispar.paste
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val WEBSITE = "https://ehsanfazli.ir"

private class Theme(val key: String, val label: String, val first: Color, val second: Color)

private val Bright = Color(0xFFF7F5F0)
private val Night = Color(0xFF08080C)
private val Themes = listOf(Theme("system", "سیستم", Bright, Night), Theme("light", "روشن", Bright, Bright), Theme("dark", "تیره", Night, Night))

@Composable
private fun Section(title: String, icon: Icons, content: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, 16, colors.text2)
        Txt(title, Modifier.semantics { heading() }, size = 14f, weight = 700, color = colors.text2)
    }
    val shape = RoundedCornerShape(20.dp)
    // A border takes room beside the content.
    Column(Modifier.fillMaxWidth().background(colors.surface, shape).outline(colors.line, shape).padding(15.dp), Arrangement.spacedBy(16.dp)) { content() }
}

@Composable
private fun Heading(label: String, hint: String? = null, size: Float = 15f, weight: Int = 700, modifier: Modifier = Modifier) = Column(modifier) {
    Txt(label, Modifier.fillMaxWidth(), size = size, weight = weight)
    if (hint != null) Txt(hint, Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
}

@Composable
private fun Choice(label: String, hint: String? = null, chips: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Heading(label, hint)
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
}

/** One chip for each value. */
@Composable
private fun <T> Chips(now: T, choose: (T) -> Unit, vararg all: Pair<T, String>) {
    for ((value, label) in all) Chip(label, { choose(value) }, selected = value == now)
}

@Composable
private fun Switched(label: String, on: Boolean, change: (Boolean) -> Unit, hint: String? = null) =
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Heading(label, hint, 14f, 600, Modifier.weight(1f))
        Toggle(on, change, label)
    }

@Composable
private fun LinkRow(icon: Icons, title: String, address: String, open: (String) -> Unit) = Focusable(
    { open(address) },
    Modifier.fillMaxWidth().heightIn(min = 52.dp).background(colors.surface2, RoundedCornerShape(14.dp)),
    ringRadius = 14.dp,
    // A link in the Expo app; "button" would be wrong.
    role = null,
    label = "$title، ${address.removePrefix("https://")}",
    padding = PaddingValues(horizontal = 12.dp),
    contentAlignment = Alignment.CenterStart,
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(icon, 20)
        Column(Modifier.weight(1f)) {
            Txt(title, Modifier.fillMaxWidth(), size = 14f, weight = 700)
            Txt(address.removePrefix("https://"), Modifier.fillMaxWidth(), size = 12f, color = colors.muted, maxLines = 1, direction = TextDirection.Ltr)
        }
        Icon(Icons.CHEVRON_LEFT, 18, colors.muted)
    }
}

@Composable
private fun Appearance(s: Settings, set: ((Settings) -> Settings) -> Unit, theme: String, setTheme: (String) -> Unit, claim: FocusClaim) = Section("ظاهر", Icons.PALETTE) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("تم برنامه", "پیش‌فرض: هماهنگ با تنظیمات سیستم")
        Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(8.dp)) {
            for (t in Themes) {
                val selected = theme == t.key
                val shape = RoundedCornerShape(16.dp)
                Focusable(
                    { setTheme(t.key) },
                    Modifier
                        .claims(claim, if (selected) START else "theme/${t.key}")
                        .weight(1f)
                        .height(92.dp)
                        .background(colors.surface2, shape)
                        .then(if (selected) Modifier.border(2.dp, colors.accent, shape) else Modifier.outline(colors.line, shape)),
                    ringRadius = 16.dp,
                    role = Role.RadioButton,
                    label = "تم ${t.label}",
                    selected = selected,
                    contentAlignment = Alignment.Center,
                    border = if (selected) 2.dp else 1.dp,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        val swatch = RoundedCornerShape(8.dp)
                        Row(Modifier.size(44.dp, 30.dp).outline(colors.lineStrong, swatch).padding(1.dp).clip(RoundedCornerShape(7.dp))) {
                            Box(Modifier.weight(1f).fillMaxHeight().background(t.first))
                            Box(Modifier.weight(1f).fillMaxHeight().background(t.second))
                        }
                        Txt(t.label, size = 13f, weight = if (selected) 700 else 600, color = if (selected) colors.text else colors.text2)
                    }
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Heading("رنگ اصلی")
        FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            for (a in Accents) {
                val selected = s.accent == a.key
                Focusable({ set { it.copy(accent = a.key) } }, ringRadius = 24.dp, role = Role.RadioButton, label = "رنگ ${a.label}", selected = selected) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(44.dp).background(a.accent, CircleShape).then(if (selected) Modifier.border(3.dp, colors.text, CircleShape) else Modifier), Alignment.Center) {
                            if (selected) Icon(Icons.CHECK, 20, a.onAccent)
                        }
                        Txt(a.label, size = 11f, weight = if (selected) 700 else 500, color = if (selected) colors.text else colors.muted)
                    }
                }
            }
        }
    }
    Choice("اندازه‌ی پوسترها") { Chips(s.density, { v -> set { it.copy(density = v) } }, "compact" to "کوچک", "normal" to "معمولی", "large" to "بزرگ") }
    Choice("ارقام") { Chips(s.digits, { v -> set { it.copy(digits = v) } }, "fa" to "فارسی ۱۲۳", "en" to "انگلیسی 123") }
    Switched("نمایش امتیاز روی پوسترها", s.showRatings, { v -> set { it.copy(showRatings = v) } })
    Switched("جابه‌جایی خودکار اسلایدر خانه", s.heroAuto, { v -> set { it.copy(heroAuto = v) } })
    Switched("کاهش حرکت و انیمیشن", s.reduceMotion, { v -> set { it.copy(reduceMotion = v) } }, "اسلایدر خانه خودکار جابه‌جا نمی‌شود")
}

@Composable
private fun HomePage(home: HomeSections, set: ((HomeSections) -> HomeSections) -> Unit) = Section("صفحه‌ی خانه", Icons.HOME) {
    Switched("ادامه‌ی تماشا", home.continueWatching, { v -> set { it.copy(continueWatching = v) } })
    Switched("لیست من", home.myList, { v -> set { it.copy(myList = v) } })
    Switched("تازه‌ترین فیلم‌ها", home.movies, { v -> set { it.copy(movies = v) } })
    Switched("سریال‌های جدید", home.series, { v -> set { it.copy(series = v) } })
    Switched("برترین‌ها از نظر IMDb", home.topRated, { v -> set { it.copy(topRated = v) } })
    Switched("ردیف ژانرها", home.genres, { v -> set { it.copy(genres = v) } })
}

@Composable
private fun Apps(kind: AppKind, installed: Set<String>, mode: String, choose: (String) -> Unit) {
    // In the order of the list, so that a chip does not move once the installed ones are known.
    for (app in appsFor(kind, window.isTv, emptySet())) Chip(if (app.id in installed) "${app.name} ✓" else app.name, { choose(app.id) }, selected = mode == app.id)
}

@Composable
private fun Playback(s: Settings, set: ((Settings) -> Settings) -> Unit, installed: Set<String>) = Section("پخش", Icons.PLAY) {
    Choice("کیفیت پیش‌فرض", "اگر این کیفیت نبود، نزدیک‌ترین کیفیت پایین‌تر پخش می‌شود") {
        Chips(s.defaultQuality, { v -> set { it.copy(defaultQuality = v) } }, "best" to "بهترین", "2160" to "4K", "1080" to "1080p", "720" to "720p", "480" to "480p · کم‌حجم")
    }
    Choice("پلیر", "برنامه‌های نصب‌شده با ✓ مشخص شده‌اند") {
        val choose = { v: String -> set { it.copy(playerMode = v) } }
        Chips(s.playerMode, choose, "internal" to "داخل برنامه", "ask" to "هر بار بپرس")
        Apps(AppKind.PLAYER, installed, s.playerMode, choose)
    }
    Choice("نمای تصویر", "می‌توانید حین پخش هم عوضش کنید") {
        Chips(s.videoFit, { v -> set { it.copy(videoFit = v) } }, "contain" to "اصلی", "cover" to "پر کردن صفحه", "fill" to "کشیده")
    }
    Choice("پرش با دکمه‌های جلو و عقب") {
        for (n in listOf(10, 15, 30)) Chip("${format.num(n)} ثانیه", { set { it.copy(skipSeconds = n) } }, selected = s.skipSeconds == n)
    }
    Switched("پخش خودکار قسمت بعد", s.autoplayNext, { v -> set { it.copy(autoplayNext = v) } })
    Switched("ادامه از جای قبلی بدون پرسش", s.autoResume, { v -> set { it.copy(autoResume = v) } })
}

@Composable
private fun Subtitles(s: Settings, set: ((Settings) -> Settings) -> Unit) = Section("زیرنویس", Icons.SUBTITLES) {
    Switched("نمایش زیرنویس", s.subtitlesEnabled, { v -> set { it.copy(subtitlesEnabled = v) } }, "وقتی فایل زیرنویس دارد، خودکار روشن می‌شود")
    Choice("زبان ترجیحی", "اگر این زبان نبود، اولین زیرنویس موجود انتخاب می‌شود") {
        Chips(s.subtitleLanguage, { v -> set { it.copy(subtitleLanguage = v) } }, "fa" to "فارسی", "en" to "انگلیسی", "auto" to "خودکار")
    }
    Choice("اندازه‌ی متن") { Chips(s.subtitleSize, { v -> set { it.copy(subtitleSize = v) } }, "sm" to "کوچک", "md" to "معمولی", "lg" to "بزرگ") }
    Choice("پس‌زمینه", "پس‌زمینه‌ی نیمه‌شفاف، متن را روی صحنه‌های روشن خوانا نگه می‌دارد") {
        Chips(s.subtitleBackground, { v -> set { it.copy(subtitleBackground = v) } }, "none" to "بدون", "soft" to "نیمه‌شفاف", "solid" to "تیره")
    }
    Choice("ارتفاع زیرنویس", "متن را بالاتر از جای معمولش نشان می‌دهد؛ برای وقتی که روی نوشته‌های خود فیلم یا لبه‌ی تلویزیون می‌افتد") {
        for (v in SUBTITLE_LIFTS) Chip(if (v == 0) "پیش‌فرض" else "${format.num(v)}٪", { set { it.copy(subtitleLift = v) } }, selected = s.subtitleLift == v)
    }
    Switched("جستجوی خودکار فایل زیرنویس", s.subtitleAutoProbe, { v -> set { it.copy(subtitleAutoProbe = v) } }, "کنار ویدیو دنبال هم‌نام .srt یا .vtt می‌گردد")
    SubtitleSample(s)
}

/** So that the choice is made by eye rather than by name. */
@Composable
private fun SubtitleSample(s: Settings) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val high = 150
    val shape = RoundedCornerShape(14.dp)
    Txt("پیش‌نمایش", Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
    // Mid-grey stands in for the picture, so contrast is judged honestly.
    Box(
        Modifier.fillMaxWidth().clip(shape).background(Color(0xFF1A1A24)).outline(colors.line, shape).padding(1.dp).background(Color(0xFF2A2A33)).height(high.dp)
            .padding(bottom = (12 + (high * s.subtitleLift / 100f).roundToInt()).dp),
        Alignment.BottomCenter,
    ) {
        val behind = when (s.subtitleBackground) {
            "none" -> Modifier
            "solid" -> Modifier.background(Night.copy(alpha = 0.86f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 4.dp)
            else -> Modifier.background(Night.copy(alpha = 0.55f), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 4.dp)
        }
        Txt("نمونه‌ی متن زیرنویس", behind, size = when (s.subtitleSize) { "sm" -> 14f; "lg" -> 24f; else -> 18f }, weight = 600, color = Color.White, align = TextAlign.Center, direction = TextDirection.Rtl)
    }
}

private fun problem(p: BackupProblem) = when (p) {
    BackupProblem.EMPTY -> "کلیپ‌بورد خالی است. ابتدا پشتیبان را کپی کنید."
    BackupProblem.TOO_LARGE -> "متن کلیپ‌بورد بیش از حد بزرگ است."
    BackupProblem.NOT_JSON, BackupProblem.NOT_BACKUP -> "متن کلیپ‌بورد یک پشتیبان ویسپار نیست."
    BackupProblem.VERSION -> "این پشتیبان از نسخه‌ی دیگری از برنامه است."
}

@Composable
private fun Data(app: VisparApp) = Section("داده‌ها", Icons.HISTORY) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val ask = rememberConfirm()
    val numbers = format
    val toaster = app.toaster

    fun save() {
        val library = app.library.value.value
        if (library.favorites.isEmpty() && library.progress.isEmpty()) return toaster.show("چیزی برای پشتیبان‌گیری نیست", Icons.ALERT)
        if (copy(context, buildBackup(library, System.currentTimeMillis()))) toaster.show("پشتیبان کپی شد. جایی امن بچسبانید", Icons.CHECK) else toaster.show("کپی انجام نشد", Icons.ALERT)
    }

    fun restore() {
        scope.launch {
            // A copied file is read whole here.
            val text = withContext(Dispatchers.IO) { paste(context) } ?: return@launch toaster.show("دسترسی به کلیپ‌بورد داده نشد", Icons.ALERT)
            val read = when (val result = withContext(Dispatchers.Default) { parseBackup(text) }) {
                is BackupResult.Read -> result.library
                is BackupResult.Failed -> return@launch toaster.show(problem(result.problem), Icons.ALERT)
            }
            val merged = mergeLibrary(app.library.value.value, read)
            if (merged.addedFavorites + merged.addedProgress + merged.updatedProgress == 0) return@launch toaster.show("همه‌ی موارد از قبل وجود دارند", Icons.CHECK)
            // Positions saved later on the other device replace older ones here; nothing newer is lowered.
            val updates = if (merged.updatedProgress > 0) " جای تماشای ${numbers.num(merged.updatedProgress)} مورد هم به نسخه‌ی تازه‌تر می‌رود." else ""
            ask("بازیابی پشتیبان", "${numbers.num(merged.addedFavorites)} مورد لیست و ${numbers.num(merged.addedProgress)} مورد تاریخچه اضافه می‌شود.$updates موارد فعلی حفظ می‌شوند.", "بازیابی") {
                app.library.update { mergeLibrary(it, read).library }
                toaster.show("بازیابی شد", Icons.CHECK)
            }
        }
    }

    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(::save, text = "کپی پشتیبان لیست و تاریخچه", icon = Icons.DOWNLOAD, look = ButtonLook.SURFACE)
        Button(::restore, text = "بازیابی از کلیپ‌بورد", icon = Icons.REFRESH, look = ButtonLook.SURFACE)
        Button({ ask("پاک کردن تاریخچه", "تاریخچه و ادامه‌ی تماشا پاک می‌شوند.", "پاک کن") {
            app.library.update { it.copy(progress = emptyMap()) }
            toaster.show("تاریخچه پاک شد", Icons.CHECK)
        } }, text = "پاک کردن تاریخچه", icon = Icons.TRASH, look = ButtonLook.SURFACE)
        Button({ ask("پاک کردن لیست من", "همه‌ی موارد لیست حذف می‌شوند.", "پاک کن") {
            app.library.update { it.copy(favorites = emptyList()) }
            toaster.show("لیست پاک شد", Icons.CHECK)
        } }, text = "پاک کردن لیست من", icon = Icons.TRASH, look = ButtonLook.SURFACE)
    }
}

@Composable
private fun Notifications(app: VisparApp, s: Settings, set: ((Settings) -> Settings) -> Unit) = Section("اعلان‌ها و نصب", Icons.BELL) {
    var waiting by remember { mutableStateOf({}) }
    val ask = askForNotifications(app) { waiting() }
    /** With the permission of the viewer. */
    fun allowed(then: () -> Unit) {
        waiting = then
        ask()
    }
    // The viewer may have been in the settings of Android meanwhile.
    var may by remember { mutableStateOf(app.notifier.allowed) }
    var blocked by remember { mutableStateOf(Kind.entries.filter(app.notifier::blocked)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        may = app.notifier.allowed
        blocked = Kind.entries.filter(app.notifier::blocked)
    }
    val on = s.notifyNewContent || s.notifyEpisodes || s.notifyNotices
    if (on && !may) {
        Heading("اعلان‌های ویسپار خاموش است", "تا اجازه‌ی اعلان ندهید، هیچ‌کدام از این‌ها به شما نمی‌رسد", 14f, 600)
        Button({ allowed { may = true } }, text = "روشن کردن اعلان‌ها", icon = Icons.BELL)
    } else if (s.notifyNewContent && Kind.NEWS in blocked || s.notifyEpisodes && Kind.EPISODES in blocked || s.notifyNotices && Kind.MESSAGES in blocked) {
        val context = LocalContext.current
        Heading("بعضی از اعلان‌ها خاموش است", "در تنظیمات اعلان اندروید برای ویسپار روشنشان کنید", 14f, 600)
        Button({ openNotificationSettings(context) }, text = "تنظیمات اعلان‌ها", icon = Icons.BELL)
    }
    Switched("اعلان فیلم و سریال جدید", s.notifyNewContent, { on ->
        if (!on) set { it.copy(notifyNewContent = false) } else allowed {
            set { it.copy(notifyNewContent = true) }
            app.toaster.show("اعلان‌ها فعال شد", Icons.BELL)
            app.scope.launch { app.news.lookForTitles(force = true) }
        }
    }, "وقتی عنوان تازه‌ای اضافه شد خبرتان می‌کنیم")
    Switched("اعلان قسمت جدید سریال‌های من", s.notifyEpisodes, { on ->
        if (!on) set { it.copy(notifyEpisodes = false) } else allowed {
            set { it.copy(notifyEpisodes = true) }
            app.scope.launch { app.news.lookForEpisodes(force = true) }
        }
    }, "برای سریال‌های لیست من و سریال‌هایی که در حال دیدنشان هستید؛ نیاز به روشن بودن اعلان‌ها")
    Switched("پیام‌های ویسپار", s.notifyNotices, { on ->
        if (!on) set { it.copy(notifyNotices = false) } else allowed { set { it.copy(notifyNotices = true) } }
    }, "خبرهای مهم و نسخه‌های جدید؛ نیاز به روشن بودن اعلان‌ها")
    if (on && may) {
        Button({ if (!app.notifier.show(Kind.MESSAGES, "ویسپار", "اعلان‌ها درست کار می‌کنند.")) app.toaster.show("اعلان ارسال نشد", Icons.ALERT) }, text = "ارسال اعلان آزمایشی", icon = Icons.BELL, look = ButtonLook.SURFACE)
    }
}

@Composable
private fun About(updates: Updates, outside: Outside) = Section("درباره", Icons.ALERT) {
    val state by updates.value.collectAsStateWithLifecycle()
    val ready = state.ready
    val news = when {
        state.check == Check.RUNNING -> "در حال بررسی…"
        ready != null -> "نسخه‌ی ${format.version(ready.release.tagName)} آماده‌ی نصب است"
        state.check == Check.DONE -> "آخرین نسخه نصب است"
        state.check == Check.FAILED -> "بررسی ناموفق بود. اینترنت را بررسی کنید."
        else -> "به‌روزرسانی خودکار بررسی می‌شود"
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).background(Night, RoundedCornerShape(16.dp)), Alignment.Center) { LogoMark(40, onDark = true) }
        Column(Modifier.weight(1f)) {
            Txt("ویسپار", Modifier.fillMaxWidth(), size = 17f, weight = 800)
            Txt("نسخه ${format.version(BuildConfig.VERSION_NAME)} · $news", Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
        }
    }
    Button(
        { if (ready != null) updates.install(outside) else updates.check() },
        Modifier.fillMaxWidth(),
        text = if (ready != null) "نصب نسخه‌ی جدید" else "بررسی به‌روزرسانی",
        icon = if (ready != null) Icons.DOWNLOAD else Icons.REFRESH,
        look = if (ready != null) ButtonLook.PRIMARY else ButtonLook.SURFACE,
        busy = state.check == Check.RUNNING,
    )
    Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
    Column {
        Txt("طراحی و توسعه", Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
        Txt("احسان فضلی", Modifier.fillMaxWidth(), size = 15f, weight = 800)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinkRow(Icons.GITHUB, "کد منبع در گیت‌هاب", REPOSITORY) { outside.browse(it) }
        LinkRow(Icons.GLOBE, "وب‌سایت توسعه‌دهنده", WEBSITE) { outside.browse(it) }
    }
}

/** Everything the viewer can choose. Each change is kept and seen at once. */
@Composable
fun SettingsScreen(app: VisparApp, claim: FocusClaim, outside: Outside) {
    val s by app.settings.value.collectAsStateWithLifecycle()
    val theme by app.theme.collectAsStateWithLifecycle()
    // Apps come and go while this one is in the background.
    var visits by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { visits++ }
    val installed by produceState(outside.known.keys, visits) { if (visits > 0) value = withContext(Dispatchers.IO) { outside.installed().keys } }

    val set = { change: (Settings) -> Settings -> app.settings.update(change) }
    val look = @Composable { Appearance(s, set, theme ?: "system", app::setTheme, claim) }
    val home = @Composable { HomePage(s.home) { change -> set { it.copy(home = change(it.home)) } } }
    val notifications = @Composable { if (!window.isTv) Notifications(app, s, set) }
    val playback = @Composable { Playback(s, set, installed) }
    val subtitles = @Composable { Subtitles(s, set) }
    val downloads = @Composable {
        if (!window.isTv) {
            Section("دانلود", Icons.DOWNLOAD) {
                Choice("دانلودر", "مثل ADM یا 1DM؛ «مرورگر» یعنی مدیر دانلود سیستم") {
                    val choose = { v: String -> set { it.copy(downloaderMode = v) } }
                    Chips(s.downloaderMode, choose, "ask" to "هر بار بپرس", "system" to "مرورگر")
                    Apps(AppKind.DOWNLOADER, installed, s.downloaderMode, choose)
                }
            }
        }
    }
    val data = @Composable { Data(app) }
    val about = @Composable { About(app.updates, outside) }

    val tv = window.isTv
    val phone = !tv && !window.isWide
    // Columns by the width of the window, so that a wide one is filled.
    val columns = when {
        !window.isWide -> listOf(listOf(look, home, notifications, playback, subtitles, downloads, data, about))
        window.width >= 1800 -> listOf(listOf(look, notifications), listOf(home, playback, downloads), listOf(subtitles, data, about))
        else -> listOf(listOf(look, home, notifications), listOf(playback, subtitles, downloads, data, about))
    }
    val widest = when (columns.size) { 1 -> 760.dp; 2 -> 1200.dp; else -> window.width.dp }
    val top = 14.dp + if (phone) statusBar else 0.dp
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().background(colors.bg).scrollsPastControls(scroll).verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = widest).fillMaxWidth().padding(start = window.gutter.dp, end = window.gutter.dp, top = top, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Txt("تنظیمات", Modifier.fillMaxWidth().semantics { heading() }, size = if (tv) 30f else 26f, weight = 800)
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                for (column in columns) Column(Modifier.weight(1f), Arrangement.spacedBy(24.dp)) { for (section in column) section() }
            }
        }
    }
}
