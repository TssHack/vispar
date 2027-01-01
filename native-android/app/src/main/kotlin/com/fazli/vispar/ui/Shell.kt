package com.fazli.vispar.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.view.animation.AnimationUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.Outside
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.AppKind
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Handler
import com.fazli.vispar.core.Page
import com.fazli.vispar.core.Pages
import com.fazli.vispar.core.PlayContext
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Progress
import com.fazli.vispar.core.Source
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.Tab
import com.fazli.vispar.core.handlerOf
import kotlin.math.PI
import kotlin.math.cos
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Where a page can lead to. */
class Links(
    val open: (Poster) -> Unit,
    val genre: (ContentType, String) -> Unit,
    val back: () -> Unit,
    val home: () -> Unit,
    val share: (Poster) -> Unit,
    /** As the settings say: here, in another app, or after a question. */
    val play: (Source, PlayContext) -> Unit,
    /** Plays here, whatever the settings say. */
    val playHere: (Source, PlayContext) -> Unit,
    /** The list of players. `here`: with the one of the app. */
    val playWith: (Source, PlayContext, here: Boolean) -> Unit,
    /** Goes on where a title was left. */
    val resume: (Progress) -> Unit,
    /** `ask`: whatever the settings say. */
    val download: (Source, title: String, ask: Boolean) -> Unit,
    val outside: Outside,
    /** A page of the app such as "/movie/5", or an address of the web. */
    val follow: (String) -> Unit,
)

private val PagesSaver = Saver<Pages, String>(
    save = { StoreJson.encodeToString(Pages.serializer(), it) },
    restore = { runCatching { StoreJson.decodeFromString(Pages.serializer(), it) }.getOrNull() },
)

private fun share(context: Context, poster: Poster) {
    val path = if (poster.type == ContentType.SERIE) "series" else "movie"
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "${poster.title} — ویسپار\nvispar://$path/${poster.id}")
    // A TV may have nothing to share with.
    runCatching { context.startActivity(Intent.createChooser(send, null)) }
}

/** The pages of the app, on top of each other. `link`: one to open now. `onPlaying`: whether the player is on top. */
@Composable
fun Shell(app: VisparApp, outside: Outside, link: Uri?, onPlaying: (Boolean) -> Unit, onFollowed: () -> Unit) {
    var pages by rememberSaveable(stateSaver = PagesSaver) { mutableStateOf(Pages()) }
    val claims = remember { HashMap<Pair<Int, Tab?>, FocusClaim>() }
    fun claim(page: Page) = claims.getOrPut(page.id to (page as? Page.Tabs)?.tab) { FocusClaim() }
    val back = {
        pages = pages.back()
        claim(pages.top).again()
    }
    BackHandler(pages.canGoBack, back)

    val context = LocalContext.current
    fun follow(to: Uri) {
        // Only a notification brings the address of a page of the web.
        if (to.scheme.equals("https", ignoreCase = true)) outside.browse("${to.normalizeScheme()}")
        // Links without "//" have no parts to ask for.
        else if (to.isHierarchical) {
            // "vispar:///movie/5" has no host.
            val path = if (to.host.isNullOrEmpty() && to.pathSegments.isNotEmpty()) to.pathSegments else listOf(to.host.orEmpty()) + to.pathSegments
            val there = pages.follow(path, to::getQueryParameter)
            if (there != null) pages = there else app.toaster.show("صفحه پیدا نشد", Icons.ALERT)
        }
    }
    LaunchedEffect(link) {
        if (link == null) return@LaunchedEffect
        follow(link)
        onFollowed()
    }
    // Asked before the first list opens, so that it opens in its order.
    LaunchedEffect(outside) { withContext(Dispatchers.IO) { outside.installed() } }
    var handing by remember { mutableStateOf<Handing?>(null) }
    // It would cover the film in a small window, where nobody can close it.
    val small = inSmallWindow()
    LaunchedEffect(small) { if (small) handing = null }
    val links = remember(context) {
        val here = { source: Source, what: PlayContext -> pages = pages.play(what, source) }
        fun ask(source: Source, what: PlayContext, here: (() -> Unit)?) {
            handing = Handing(AppKind.PLAYER, source.url, what.title, here)
        }
        Links(
            open = { pages = pages.open(it.type, it.id, it.title) },
            genre = { type, genre -> pages = pages.genre(type, genre) },
            back = back,
            home = { pages = pages.home() },
            share = { share(context, it) },
            play = { source, what ->
                when (val to = handlerOf(app.settings.value.value.playerMode)) {
                    Handler.Own -> here(source, what)
                    Handler.Ask -> ask(source, what) { here(source, what) }
                    is Handler.App -> outside.open(to.app, source.url, what.title)
                }
            },
            playHere = here,
            playWith = { source, what, own -> ask(source, what, if (own) ({ here(source, what) }) else null) },
            resume = { p ->
                val at = p.episode
                pages = pages.play(PlayContext(p.poster.type, p.poster.id, p.poster.title, at?.seasonIndex, at?.episodeIndex), episodeId = at?.episodeId)
            },
            download = { source, title, ask ->
                when (val to = handlerOf(app.settings.value.value.downloaderMode, ask)) {
                    Handler.Own -> outside.download(source.url)
                    Handler.Ask -> handing = Handing(AppKind.DOWNLOADER, source.url, title)
                    is Handler.App -> outside.open(to.app, source.url, title)
                }
            },
            outside = outside,
            follow = { follow(Uri.parse(if (it.startsWith("/")) "vispar:/$it" else it)) },
        )
    }

    val kept = rememberSaveableStateHolder()
    val playing = pages.top is Page.Player
    SideEffect { onPlaying(playing) }
    val net by app.connection.value.collectAsStateWithLifecycle()
    val strip = net.cutOff && !playing
    Column(Modifier.fillMaxSize().background(colors.bg)) {
        if (strip) OfflineStrip(app) { claim(pages.top).again() }
        CompositionLocalProvider(LocalUnderStrip provides strip) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // Like every page of a TV, the player fades in and out.
                val fading = remember { HashSet<Int>() }
                pages.top.let { if (it is Page.Player) fading += it.id }
                PageTransitions(pages.top.id, fading) { id ->
                    // A page that was closed is still drawn while it leaves.
                    val last = remember { arrayOf(pages.find(id)) }
                    val page = pages.find(id)?.also { last[0] = it } ?: last[0] ?: return@PageTransitions
                    // Its place and filters are kept while others lie on top of it, and go with it.
                    DisposableEffect(id) {
                        onDispose {
                            if (pages.find(id) == null) {
                                kept.removeState(id)
                                claims.keys.removeAll { it.first == id }
                            }
                        }
                    }
                    val onTop = id == pages.top.id
                    kept.SaveableStateProvider(id) {
                        CompositionLocalProvider(LocalOnTop provides onTop) {
                            Box(Modifier.fillMaxSize().inert(!onTop)) {
                                when (page) {
                                    is Page.Tabs -> TabsPage(app, page, claim(page), links, { pages = pages.select(id, it) }, { pages = pages.search(it) }, { pages = pages.taken(id) })
                                    is Page.Title -> TitleScreen(app, page, claim(page), links)
                                    is Page.Player -> PlayerScreen(app, page, onTop, links)
                                }
                            }
                        }
                        claim(page).StartOverIfGone()
                    }
                }
            }
        }
    }
    handing?.let { what ->
        val keep = { mode: String -> app.settings.update { if (what.kind == AppKind.PLAYER) it.copy(playerMode = mode) else it.copy(downloaderMode = mode) } }
        AppsSheet(what, outside, keep) { handing = null }
    }
}

/** A page that is on its way out is still drawn, and soon not even that: a tap or a key must not reach it. */
private fun Modifier.inert(leaving: Boolean) = this
    .pointerInput(leaving) {
        if (leaving) awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
    }
    .onPreviewKeyEvent { leaving && it.key != Key.Back }

@Composable
private fun TabsPage(app: VisparApp, page: Page.Tabs, claim: FocusClaim, links: Links, select: (Tab) -> Unit, search: (String) -> Unit, taken: () -> Unit) {
    val kept = rememberSaveableStateHolder()
    // One content that moves: turning a tablet or a phone puts it in another frame, with its filters and its place.
    val content = remember {
        movableContentOf { page: Page.Tabs, claim: FocusClaim, select: (Tab) -> Unit, taken: () -> Unit ->
            val tab = page.tab
            kept.SaveableStateProvider(tab) {
                when (tab) {
                    Tab.HOME -> HomeScreen(app, links, claim, select)
                    Tab.MOVIES -> CatalogScreen(app, ContentType.MOVIE, tab.longLabel, claim, page.asked, taken, links.open)
                    Tab.SERIES -> CatalogScreen(app, ContentType.SERIE, tab.longLabel, claim, page.asked, taken, links.open)
                    Tab.SEARCH -> SearchScreen(app, claim, page.asked, taken, links.open)
                    Tab.LIBRARY -> LibraryScreen(app, claim, links)
                    Tab.SETTINGS -> SettingsScreen(app, claim, links.outside)
                }
            }
        }
    }
    when {
        window.isTv -> Row(Modifier.fillMaxSize().background(colors.bg)) {
            SideRail(page.tab, select)
            Box(Modifier.weight(1f)) { content(page, claim, select, taken) }
        }
        window.isWide -> Column(Modifier.fillMaxSize().background(colors.bg)) {
            TopNav(page.tab, select, search, Modifier.padding(top = statusBar))
            Box(Modifier.weight(1f)) { content(page, claim, select, taken) }
        }
        else -> Column(Modifier.fillMaxSize().background(colors.bg)) {
            Box(Modifier.weight(1f)) { content(page, claim, select, taken) }
            BottomNav(page.tab, select)
        }
    }
}

/** `accelerate_decelerate` of Android. */
private val SlowAtEnds = Easing { (cos((it + 1) * PI) / 2 + 0.5).toFloat() }

/** The movements of the Expo app: those of the pages of Android itself, before and since version 13, and a fade on TVs. */
@Composable
private fun PageTransitions(top: Int, fading: Set<Int>, page: @Composable (Int) -> Unit) {
    val still = reducedMotion
    val tv = window.isTv
    val context = LocalContext.current
    val slide = remember {
        if (Build.VERSION.SDK_INT < 33) null else AnimationUtils.loadInterpolator(context, android.R.interpolator.fast_out_extra_slow_in).let { curve -> Easing(curve::getInterpolation) }
    }
    AnimatedContent(
        top,
        Modifier.fillMaxSize(),
        transitionSpec = {
            val opens = targetState > initialState
            val (enter, exit) = when {
                still -> EnterTransition.None to ExitTransition.None
                tv || initialState in fading || targetState in fading -> fadeIn(tween(150)) to fadeOut(tween(150))
                slide != null && opens -> slideInHorizontally(tween(450, easing = slide)) { it / 10 } + fadeIn(tween(83, 50, LinearEasing)) to slideOutHorizontally(tween(450, easing = slide)) { -it / 10 }
                slide != null -> slideInHorizontally(tween(450, easing = slide)) { -it / 10 } to slideOutHorizontally(tween(450, easing = slide)) { it / 10 } + fadeOut(tween(83, 35, LinearEasing))
                opens -> scaleIn(tween(200, easing = SlowAtEnds), 0.85f) + fadeIn(tween(100, 100, SlowAtEnds)) to scaleOut(tween(200, easing = SlowAtEnds), 1.15f) + fadeOut(tween(100, 100, SlowAtEnds), 0.4f)
                else -> scaleIn(tween(200, easing = SlowAtEnds), 1.15f) + fadeIn(tween(100, 50, SlowAtEnds)) to scaleOut(tween(200, easing = SlowAtEnds), 0.85f) + fadeOut(tween(100, 50, SlowAtEnds))
            }
            // The page that was opened later is always the one in front.
            ContentTransform(enter, exit, targetContentZIndex = targetState.toFloat(), sizeTransform = null)
        },
        label = "pages",
    ) { page(it) }
}
