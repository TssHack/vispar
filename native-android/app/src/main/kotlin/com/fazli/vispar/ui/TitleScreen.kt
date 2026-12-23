package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Library
import com.fazli.vispar.core.Page
import com.fazli.vispar.core.PlayContext
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Season
import com.fazli.vispar.core.TitleMetrics
import com.fazli.vispar.core.clampSeason
import com.fazli.vispar.core.isFavorite
import com.fazli.vispar.core.isStreamOnly
import com.fazli.vispar.core.joinMeta
import com.fazli.vispar.core.lastEpisode
import com.fazli.vispar.core.locateEpisode
import com.fazli.vispar.core.nextUp
import com.fazli.vispar.core.parseDescription
import com.fazli.vispar.core.pickSource
import com.fazli.vispar.core.progressKey
import com.fazli.vispar.core.saved
import com.fazli.vispar.core.shortQuality
import com.fazli.vispar.core.similarTo
import com.fazli.vispar.core.titleMetrics
import com.fazli.vispar.core.withFavorite
import com.fazli.vispar.data.Load
import kotlinx.coroutines.launch

/** Places of the remote besides the play button. */
private const val LIST = "list"
private const val RETRY = "retry"

/** Text has nothing the remote could stop on. Where no control follows, up and down move the page itself. */
@Composable
private fun Modifier.scrollsPastControls(list: LazyListState): Modifier {
    if (!window.isTv) return this
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    return onKeyEvent {
        val down = it.key == Key.DirectionDown
        if (it.type != KeyEventType.KeyDown || !down && it.key != Key.DirectionUp) return@onKeyEvent false
        if (focus.moveFocus(if (down) FocusDirection.Down else FocusDirection.Up)) return@onKeyEvent true
        if (!(if (down) list.canScrollForward else list.canScrollBackward)) return@onKeyEvent false
        val half = list.layoutInfo.viewportSize.height / 2f
        scope.launch { list.animateScrollBy(if (down) half else -half) }
        true
    }
}

/** The page of a film or a series. */
@Composable
fun TitleScreen(app: VisparApp, page: Page.Title, claim: FocusClaim, links: Links) {
    val key = page.key
    val state by remember(key) { app.titles.of(key) }.collectAsStateWithLifecycle()
    when (val now = state) {
        is Load.Loading -> {
            // Also when the app asks again by itself: "try again" had the remote, and it is gone.
            LaunchedEffect(Unit) { claim.handTo(START) }
            Placeholder(links) { Wheel(colors.accent) }
        }
        is Load.Failed -> Placeholder(links) {
            Box(Modifier.claims(claim, START).focusGroup()) {
                ErrorState(errorText(now.error), { app.titles.load(key) })
            }
        }
        is Load.Done -> {
            val poster = now.value
            if (poster != null) TitlePage(app, poster, claim, links) else NotFound("این مورد پیدا نشد", "شاید حذف شده باشد یا لینک اشتباه است.", links, Modifier.claims(claim, START))
        }
    }
}

/** Without its title yet: the way back is already in place. */
@Composable
private fun Placeholder(links: Links, content: @Composable () -> Unit) = Box(Modifier.fillMaxSize().background(colors.bg), contentAlignment = Alignment.Center) {
    content()
    BackButton(links.back, Modifier.align(Alignment.TopStart))
}

@Composable
fun NotFound(title: String, body: String, links: Links, button: Modifier) = Column(
    Modifier.fillMaxSize().background(colors.bg),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    EmptyState(title, body)
    Button(links.home, button, text = "بازگشت به خانه", look = ButtonLook.SURFACE)
}

/** Not on TVs, where the remote has a key for it. */
@Composable
private fun BackButton(onBack: () -> Unit, modifier: Modifier) {
    if (window.isTv) return
    val shape = RoundedCornerShape(14.dp)
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(modifier.padding(top = top + 12.dp, start = window.gutter.dp)) {
        Focusable(
            onBack,
            Modifier.size(44.dp).background(Cinema.scrim.copy(alpha = 0.55f), shape).outline(Color.White.copy(alpha = 0.12f), shape),
            ringRadius = 14.dp,
            label = "بازگشت",
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.BACK, 20, Cinema.onImage) }
    }
}

@Composable
private fun TitlePage(app: VisparApp, poster: Poster, claim: FocusClaim, links: Links) {
    val library by app.library.value.collectAsStateWithLifecycle()
    val m = titleMetrics(window)
    val gap = if (window.isWide || window.isTv) 28.dp else 18.dp
    val list = rememberLazyListState()
    // From what the app has read so far.
    val similar = remember(poster) { similarTo(poster, app.known) }
    val settings by app.settings.value.collectAsStateWithLifecycle()
    val show = if (poster.type == ContentType.SERIE) seriesPart(app, poster, library, m, gap, claim, links) else moviePart(poster, library, settings.defaultQuality, gap, claim, links)

    Box(Modifier.fillMaxSize().background(colors.bg)) {
        LazyColumn(Modifier.fillMaxSize().scrollsPastControls(list), list, PaddingValues(bottom = 48.dp)) {
            item(key = "top", contentType = "top") { Top(app, poster, library, m, gap, show.meta, claim, links, show.action) }
            show.body(this)
            if (similar.isNotEmpty()) {
                item(key = "similar", contentType = "similar") {
                    Box(Modifier.padding(top = 12.dp)) {
                        Rail(
                            if (poster.type == ContentType.SERIE) "سریال‌های مشابه" else "فیلم‌های مشابه",
                            similar,
                            { p, modifier -> PosterCard(p, window.posterWidth, library.marks(p), settings.showRatings, { links.open(p) }, modifier) },
                            claim,
                        )
                    }
                }
            }
        }
        // Once the picture has scrolled away, text would run under the clock of the phone.
        val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val after = with(LocalDensity.current) { 200.dp.toPx() }
        val covered by remember(after) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > after } }
        if (covered && top > 0.dp) Box(Modifier.fillMaxWidth().height(top).background(colors.bg.copy(alpha = 0.96f)))
    }
}

/** What differs between a film and a series. */
private class Part(val meta: String?, val action: (@Composable () -> Unit)?, val body: LazyListScope.() -> Unit)

@Composable
private fun Section(top: Dp, spacing: Dp = 10.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(start = window.gutter.dp, end = window.gutter.dp, top = top), Arrangement.spacedBy(spacing), content = content)

@Composable
private fun SectionTitle(title: String, count: String? = null) = Row(Modifier.fillMaxWidth()) {
    Txt(title, Modifier.weight(1f).alignByBaseline().semantics { heading() }, size = 16f, weight = 800)
    if (count != null) Txt(count, Modifier.alignByBaseline(), size = 12f, color = colors.muted)
}

@Composable
private fun moviePart(movie: Poster, library: Library, quality: String, gap: Dp, claim: FocusClaim, links: Links): Part {
    val context = remember(movie) { PlayContext(movie.type, movie.id, movie.title) }
    val source = remember(movie, quality) { pickSource(movie.sources, quality) }
    // A button that does nothing cannot have the remote.
    LaunchedEffect(source == null) { if (source == null) claim.moveFrom(START, LIST) }
    val seen = library.progress[progressKey(movie.type, movie.id)]
    val short = source?.let { shortQuality(it.quality) }.orEmpty()
    val label = when {
        source == null -> "لینک پخش موجود نیست"
        seen != null && seen.resumable -> "ادامه از ${format.clock(seen.position)}"
        short.isNotEmpty() -> "پخش · $short"
        else -> "پخش"
    }
    val specs = listOf(
        "سال" to format.year(movie.year),
        "مدت" to movie.duration?.let(format::num).orEmpty(),
        "کشور" to movie.country.joinToString("، ") { it.title },
        "امتیاز IMDb" to format.score(movie.imdb).let { if (it.isEmpty()) "" else "$it از ${format.num(10)}" },
        "ژانر" to movie.genres.joinToString("، ") { it.title },
    ).filter { it.second.isNotEmpty() }
    return Part(
        meta = null,
        action = {
            Button({ if (source != null) links.play(source, context) }, Modifier.claims(claim, START), label, Icons.PLAY, large = true, enabled = source != null)
            // On narrow phones it would squeeze the play button, and every file below has one of its own.
            if (source != null && !isStreamOnly(source) && !window.isTv && window.width >= 400) {
                Button({ links.download(source, movie.title, false) }, icon = Icons.DOWNLOAD, look = ButtonLook.SURFACE, large = true, label = "دانلود")
            }
        },
    ) {
        item(key = "files", contentType = "files") {
            Section(gap) {
                SectionTitle("کیفیت‌ها", "${format.num(movie.sources.size)} منبع")
                SourceList(movie.sources, context, links, claim)
            }
        }
        item(key = "specs", contentType = "specs") {
            Section(gap) {
                SectionTitle("مشخصات")
                // As many as fit at 150 dp; those of the last line grow until it is full.
                val beside = maxOf(1, (window.width - window.gutter * 2 + 10) / 160)
                for (row in specs.chunked(beside)) {
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for ((name, value) in row) {
                            Column(
                                Modifier.weight(1f).fillMaxHeight().background(colors.surface, RoundedCornerShape(14.dp)).padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Txt(name, Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
                                Txt(value, Modifier.fillMaxWidth(), weight = 700)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun seriesPart(app: VisparApp, show: Poster, library: Library, m: TitleMetrics, gap: Dp, claim: FocusClaim, links: Links): Part {
    val load by remember(show.id) { app.seasons.of(show.id) }.collectAsStateWithLifecycle()
    val seasons: List<Season> = (load as? Load.Done)?.value.orEmpty()
    val loading = load is Load.Loading
    val error = (load as? Load.Failed)?.error
    // The season the viewer chose; until then the one they were watching.
    var chosen by rememberSaveable { mutableStateOf<Int?>(null) }
    var files by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val last = library.lastEpisode(show.id)
    val at = last?.let { locateEpisode(seasons, it.seasonIndex, it.episodeIndex, it.episodeId) }
    val s = clampSeason(chosen ?: at?.first ?: 0, seasons.size)
    val season = seasons.getOrNull(s)
    val numbers = format
    fun name(i: Int) = seasons.getOrNull(i)?.title?.takeIf { it.isNotEmpty() }?.let(numbers::num) ?: "فصل ${numbers.num(i + 1)}"
    fun context(s: Int, e: Int) = PlayContext(show.type, show.id, show.title, s, e)
    fun play(s: Int, e: Int) {
        val episode = seasons.getOrNull(s)?.episodes?.getOrNull(e) ?: return
        val source = app.fileFor(show.type, show.id, episode.sources)
        if (source != null) links.play(source, context(s, e)) else app.toaster.show("برای این قسمت لینکی ثبت نشده", Icons.ALERT)
    }
    val next = nextUp(seasons, last)
    // The button that waits for the episodes goes away when there are none, and "try again" when they are asked for.
    val without = next == null && !loading
    LaunchedEffect(without) { if (without) claim.moveFrom(START, LIST) else claim.moveFrom(RETRY, START) }

    files?.let { (fs, fe) ->
        val episode = seasons.getOrNull(fs)?.episodes?.getOrNull(fe) ?: return@let
        val number = "قسمت ${numbers.num(fe + 1)}"
        QualitySheet(
            if (episode.title.isEmpty()) number else numbers.num(episode.title),
            joinMeta(show.title, name(fs), number),
            episode.sources,
            context(fs, fe),
            links,
        ) { files = null }
    }

    return Part(
        meta = if (seasons.isEmpty()) null else "${numbers.num(seasons.size)} فصل · ${numbers.num(seasons.sumOf { it.episodes.size })} قسمت",
        action = if (without) {
            null
        } else {
            {
                Button(
                    {
                        if (next != null) {
                            chosen = next.s
                            play(next.s, next.e)
                        }
                    },
                    Modifier.claims(claim, START),
                    if (next == null) "در حال بارگذاری قسمت‌ها" else "${if (next.resume) "ادامه‌ی" else "پخش"} ${name(next.s)} · قسمت ${numbers.num(next.e + 1)}",
                    Icons.PLAY,
                    large = true,
                    busy = next == null,
                )
            }
        },
    ) body@{
        if (season == null) {
            item(key = "waiting", contentType = "waiting") {
                Section(gap, 12.dp) {
                    when {
                        loading -> {
                            Skeleton(Modifier.fillMaxWidth().height(50.dp), 16.dp)
                            repeat(3) { Skeleton(Modifier.fillMaxWidth().height(78.dp), 12.dp) }
                        }
                        error != null -> Box(Modifier.fillMaxWidth().claims(claim, RETRY).focusGroup(), contentAlignment = Alignment.Center) {
                            ErrorState(errorText(error), { app.seasons.load(show.id) }, compact = true)
                        }
                        else -> Txt("هنوز قسمتی برای این سریال ثبت نشده است.", Modifier.fillMaxWidth(), size = 13f, color = colors.muted)
                    }
                }
            }
            return@body
        }
        item(key = "seasons", contentType = "seasons") {
            Section(gap, 14.dp) {
                SeasonTabs(seasons.indices.map(::name), s, claim) { chosen = it }
                SectionTitle("قسمت‌ها", "${format.num(season.episodes.size)} قسمت")
            }
        }
        val lines = season.episodes.indices.chunked(m.columns)
        items(lines.size, contentType = { "episodes" }) { line ->
            Row(
                Modifier.fillMaxWidth().padding(start = window.gutter.dp, end = window.gutter.dp, top = 14.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                for (i in lines[line]) {
                    val episode = season.episodes[i]
                    // One without a number is known by its place.
                    val number = if (episode.id != 0L) episode.id else s * 1000L + i
                    EpisodeRow(
                        show, episode, i,
                        progress = library.progress[progressKey(show.type, show.id, number)],
                        current = at == s to i,
                        artWidth = m.art,
                        modifier = (m.episode?.let { Modifier.width(it.dp) } ?: Modifier.weight(1f)).fillMaxHeight(),
                        play = Modifier.claims(claim, "$s/$i"),
                        more = Modifier.claims(claim, "$s/$i/more"),
                        onPlay = { play(s, i) },
                        onMore = { files = s to i },
                    )
                }
            }
        }
    }
}

@Composable
private fun SeasonTabs(names: List<String>, current: Int, claim: FocusClaim, onChoose: (Int) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        Row(Modifier.selectableGroup().background(colors.surface, shape).outline(colors.line, shape).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            names.forEachIndexed { i, name ->
                val active = i == current
                Focusable(
                    { onChoose(i) },
                    Modifier.claims(claim, "season/$i").widthIn(min = 84.dp).height(40.dp).background(if (active) colors.chipActiveBg else Color.Transparent, RoundedCornerShape(12.dp)),
                    ringRadius = 12.dp,
                    role = Role.Tab,
                    selected = active,
                    padding = PaddingValues(horizontal = 14.dp),
                    contentAlignment = Alignment.Center,
                ) { Txt(name, weight = if (active) 800 else 600, color = if (active) colors.chipActiveText else colors.text2, line = 1.4f) }
            }
        }
    }
}

/** Buttons beside each other on as many lines as they need. The first one takes what is left of its line (`flexGrow`). */
@Composable
private fun WrapRow(modifier: Modifier, grow: Boolean, content: @Composable () -> Unit) = Layout(content, modifier) { children, limits ->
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
    if (grow && children.isNotEmpty()) widths[0] += limits.maxWidth - lines[0].sumOf { widths[it] } - gap * (lines[0].size - 1)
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

/** The picture behind, the poster, the name, the buttons and the story. */
@Composable
private fun Top(app: VisparApp, poster: Poster, library: Library, m: TitleMetrics, gap: Dp, extraMeta: String?, claim: FocusClaim, links: Links, action: (@Composable () -> Unit)?) {
    val big = window.isWide || window.isTv
    val genres = remember(poster) { poster.genres.map { it.title }.distinct() }
    val bg = colors.bg

    val chips = @Composable { if (genres.isNotEmpty()) GenreChips(genres, claim) { links.genre(poster.type, it) } }
    val buttons = @Composable {
        val favorite = library.isFavorite(poster.type, poster.id)
        WrapRow((if (big) Modifier.widthIn(max = 640.dp) else Modifier).fillMaxWidth(), grow = action != null) {
            action?.invoke()
            Button(
                {
                    app.library.update { it.withFavorite(poster.saved(), !favorite, System.currentTimeMillis()) }
                    if (favorite) app.toaster.show("از لیست من حذف شد", Icons.BOOKMARK) else app.toaster.show("به لیست من اضافه شد", Icons.BOOKMARK_FILLED)
                },
                Modifier.claims(claim, LIST),
                icon = if (favorite) Icons.BOOKMARK_FILLED else Icons.BOOKMARK,
                look = ButtonLook.SURFACE,
                large = true,
                label = if (favorite) "حذف از لیست من" else "افزودن به لیست من",
            )
            Button({ links.share(poster) }, Modifier.claims(claim, "share"), icon = Icons.SHARE, look = ButtonLook.SURFACE, large = true, label = "اشتراک‌گذاری")
        }
    }

    Box {
        Art(poster.cover.ifEmpty { poster.image }, poster.id, Modifier.fillMaxWidth().height(m.backdrop.dp), radius = 0.dp) {
            Box(
                Modifier.matchParentSize().drawBehind {
                    drawRect(Brush.verticalGradient(0f to Cinema.scrim.copy(alpha = 0.45f), 0.3f to Cinema.scrim.copy(alpha = 0f), 0.7f to Cinema.scrim.copy(alpha = 0.6f), 1f to bg))
                },
            )
            BackButton(links.back, Modifier)
        }
        Column(
            Modifier.fillMaxWidth().padding(start = window.gutter.dp, end = window.gutter.dp, top = if (big) 200.dp else (m.backdrop - 110).dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(if (big) 32.dp else 16.dp), verticalAlignment = if (big) Alignment.Top else Alignment.Bottom) {
                Art(poster.image, poster.id, Modifier.size(m.poster.dp, (m.poster * 1.5f).dp).outline(Color.White.copy(alpha = 0.08f), RoundedCornerShape(Radius.poster)))
                if (big) {
                    Column(Modifier.weight(1f).padding(top = 80.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Names(poster, extraMeta, big)
                            chips()
                        }
                        buttons()
                    }
                } else {
                    Column(Modifier.weight(1f).padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { Names(poster, extraMeta, big) }
                }
            }
            if (!big) {
                if (genres.isNotEmpty()) chips()
                buttons()
            }
            Story(poster, big, claim)
        }
    }
}

@Composable
private fun Names(poster: Poster, extraMeta: String?, big: Boolean) {
    if (poster.type == ContentType.SERIE) {
        Box(Modifier.background(colors.surface2, CircleShape).padding(horizontal = 10.dp)) { Txt("سریال", size = 12f, weight = 700, line = 1.8f) }
    }
    Txt(poster.title, Modifier.fillMaxWidth().semantics { heading() }, size = if (big) 44f else 26f, weight = 800, line = 1.2f)
    val countries = poster.country.map { it.title }.filter { it.isNotEmpty() }.take(2).joinToString("، ")
    val meta = joinMeta(format.year(poster.year), poster.duration?.let(format::num), extraMeta, countries)
    if (meta.isNotEmpty()) Txt(meta, Modifier.fillMaxWidth(), size = if (big) 15f else 13f, color = colors.text2)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ImdbBadge(poster.imdb, large = true)
        val own = format.score(poster.rating)
        if (own.isNotEmpty()) {
            Row(
                Modifier.background(colors.surface2, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.STAR, 12, colors.accent)
                Txt("ویسپار $own", size = 12f, weight = 700, line = 1.8f)
            }
        }
    }
}

private val People = listOf("director" to "کارگردان", "cast" to "ستارگان", "language" to "زبان", "ageRating" to "رده‌ی سنی", "network" to "شبکه")

@Composable
private fun Story(poster: Poster, big: Boolean, claim: FocusClaim) {
    val card = remember(poster) { parseDescription(poster.description) }
    val people = remember(card) { People.mapNotNull { (key, name) -> card.fields[key]?.takeIf { it.isNotEmpty() }?.let { name to it } } }
    if (card.synopsis.isEmpty() && people.isEmpty()) return
    var whole by rememberSaveable { mutableStateOf(false) }
    // Phones and small tablets keep a width that reads well.
    Column(if (big) Modifier else Modifier.widthIn(max = 820.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (card.synopsis.isNotEmpty()) {
            Txt("داستان", Modifier.fillMaxWidth().semantics { heading() }, size = 16f, weight = 800)
            Txt(card.synopsis, Modifier.fillMaxWidth(), size = if (big) 15f else 14f, color = colors.text2, line = 1.9f, maxLines = if (whole) Int.MAX_VALUE else 4)
        }
        if (people.isNotEmpty()) {
            Column(Modifier.padding(top = if (card.synopsis.isEmpty()) 0.dp else 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for ((name, value) in people) Txt(value, Modifier.fillMaxWidth(), size = 13f, color = colors.text2, line = 1.7f, lead = "$name: ")
            }
        }
        if (card.synopsis.length > 180) {
            Focusable({ whole = !whole }, Modifier.claims(claim, "whole"), ringRadius = 8.dp, padding = PaddingValues(vertical = 4.dp)) {
                Txt(if (whole) "بستن" else "بیشتر بخوانید", size = 13f, weight = 700, color = colors.accentText)
            }
        }
    }
}
