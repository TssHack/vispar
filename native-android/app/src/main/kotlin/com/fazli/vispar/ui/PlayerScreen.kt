package com.fazli.vispar.ui

import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.fazli.vispar.VisparApp
import com.fazli.vispar.copy
import com.fazli.vispar.paste
import com.fazli.vispar.core.AudioChoice
import com.fazli.vispar.core.AudioTrack
import com.fazli.vispar.core.BackStep
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Decoder
import com.fazli.vispar.core.EngineTrack
import com.fazli.vispar.core.Page
import com.fazli.vispar.core.PlayContext
import com.fazli.vispar.core.PlayStatus
import com.fazli.vispar.core.Playback
import com.fazli.vispar.core.PlaybackChoice
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Resolved
import com.fazli.vispar.core.Sleep
import com.fazli.vispar.core.Source
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.SubtitleChoice
import com.fazli.vispar.core.SubtitleSession
import com.fazli.vispar.core.SubtitleView
import com.fazli.vispar.core.alternatives
import com.fazli.vispar.core.backStep
import com.fazli.vispar.core.containerOf
import com.fazli.vispar.core.describeAudio
import com.fazli.vispar.core.diagnostic
import com.fazli.vispar.core.explainPlaybackError
import com.fazli.vispar.core.find
import com.fazli.vispar.core.findAudio
import com.fazli.vispar.core.hideDelay
import com.fazli.vispar.core.isPersian
import com.fazli.vispar.core.isTrailer
import com.fazli.vispar.core.liftBy
import com.fazli.vispar.core.needsScreen
import com.fazli.vispar.core.progressKey
import com.fazli.vispar.core.recovery
import com.fazli.vispar.core.remember
import com.fazli.vispar.core.rememberSubtitle
import com.fazli.vispar.core.resolveEpisode
import com.fazli.vispar.core.retrying
import com.fazli.vispar.core.saved
import com.fazli.vispar.core.shortQuality
import com.fazli.vispar.core.sortSources
import com.fazli.vispar.core.subtitleKey
import com.fazli.vispar.core.subtitleLink
import com.fazli.vispar.core.withProgress
import com.fazli.vispar.data.Load
import com.fazli.vispar.player.Engine
import com.fazli.vispar.player.MediaButtons
import com.fazli.vispar.player.Remote
import com.fazli.vispar.player.SubtitleFiles
import com.fazli.vispar.player.Told
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** What stays when another file or another episode takes over. */
@Stable
private class Frame(full: Boolean, fit: String, private var left: Pair<String, Attempt>? = null) {
    var full by mutableStateOf(full)

    /** contain, cover or fill */
    var fit by mutableStateOf(fit)

    /** Someone is watching, so the screen must not go dark. */
    var watched by mutableStateOf(true)

    var sleep by mutableStateOf<Sleep>(Sleep.Off)

    /** On the screen now. */
    var film: Film? = null

    /** Where the viewer left this page, when another one covered it or Android closed the app. */
    fun leftAt(page: Page.Player): Attempt? = left?.takeIf { it.first == page.toString() }?.second

    companion object {
        val Keeper = listSaver<Frame, Any?>(
            save = { frame ->
                val film = frame.film
                val attempt = film?.left()
                val rest: List<Any?> = if (attempt == null) emptyList() else listOf(
                    film.page.toString(),
                    StoreJson.encodeToString(Source.serializer(), attempt.source),
                    attempt.position,
                    attempt.rate,
                    attempt.muted,
                    attempt.volume,
                    attempt.resumed,
                    attempt.audio?.language,
                    attempt.audio?.label,
                )
                listOf(frame.full, frame.fit) + rest
            },
            restore = { all ->
                val left = if (all.size < 11) null else all[2] as String to Attempt(
                    StoreJson.decodeFromString(Source.serializer(), all[3] as String),
                    position = all[4] as Double,
                    playing = false,
                    rate = all[5] as Double,
                    muted = all[6] as Boolean,
                    volume = all[7] as Double,
                    resumed = all[8] as Boolean,
                    audio = (all[9] as String?)?.let { AudioChoice(it, all[10] as String) },
                )
                Frame(all[0] as Boolean, all[1] as String, left)
            },
        )
    }
}

/** How a file is to be played: the first one as it was asked for, a later one from where the last one got to. */
private class Attempt(
    val source: Source,
    /** Given up without asking the viewer. */
    val failed: List<String> = emptyList(),
    val position: Double = 0.0,
    val playing: Boolean = true,
    val rate: Double = 1.0,
    val muted: Boolean = false,
    val volume: Double = 1.0,
    /** The viewer has been asked, or did not need to be, where to start. */
    val resumed: Boolean = false,
    val audio: AudioChoice? = null,
)

/** Nothing to play yet. */
private object Silence : Playback {
    override fun play() = Unit
    override fun pause() = Unit
    override fun seek(seconds: Double) = Unit
    override fun rate(rate: Double) = Unit
    override fun volume(volume: Double, muted: Boolean) = Unit
    override fun audio(id: String) = Unit
    override fun subtitle(id: String?) = Unit
}

private const val FROZEN_MS = 30_000L
private const val SAVE_EVERY = 5

/** One file on the screen: what has happened to it so far and what the viewer does with it. */
@Stable
private class Film(private val app: VisparApp, private val frame: Frame, val page: Page.Player, private val attempt: Attempt?, val decoder: Decoder) {
    /** Both are known once the catalogue has answered. */
    var poster: Poster? = null
    var found = Resolved()

    var ended by mutableStateOf(false)
        private set

    /** The next episode starts by itself in so many seconds. */
    var countdown by mutableStateOf<Int?>(null)

    /** Offered to go on from here. */
    var resumeAt by mutableStateOf<Double?>(null)
    var wanted by mutableStateOf(attempt?.playing ?: true)
        private set
    var resumed = attempt?.resumed ?: false

    private var started = false
    private var position = attempt?.position ?: 0.0
    private val openedAt = SystemClock.elapsedRealtime()
    private var readyMs: Long? = null
    private var stalls = 0
    private var savedAt = 0.0

    private val choices get() = app.playback.value.value[progressKey(page.kind, page.title)]
    private val wantedAudio = attempt?.audio ?: choices?.audio
    private var audioSettled = wantedAudio == null

    /** Where the position is kept. A trailer has none: it would take the place of the film's. */
    val key: String? get() = if (attempt == null || page.title == 0L || isTrailer(attempt.source)) null else progressKey(page.kind, page.title, found.episode?.episodeId)
    val placed get() = page.kind == ContentType.MOVIE || found.episode != null

    /** Runs as long as the film is on the screen. */
    suspend fun follow() = coroutineScope {
        launch {
            decoder.status.collect {
                if (it == PlayStatus.READY && !started) {
                    started = true
                    readyMs = SystemClock.elapsedRealtime() - openedAt
                } else if (it == PlayStatus.LOADING && started && wanted) {
                    stalls++
                }
            }
        }
        launch {
            decoder.time.collect {
                if (started && decoder.status.value == PlayStatus.READY && it > 0) position = it
                if (abs(it - savedAt) >= SAVE_EVERY) {
                    savedAt = it
                    save()
                }
            }
        }
        launch { decoder.playing.collect { if (it) leaveEnd() else save() } }
        launch { combine(decoder.audio, decoder.status, ::Pair).collect { (tracks, status) -> if (status == PlayStatus.READY) restoreAudio(tracks) } }
        launch { decoder.endings.drop(1).collect { finish() } }
    }

    /** Some files say they play while their clock stands still. */
    suspend fun watch() = combine(decoder.status, decoder.playing, decoder.time, ::Triple).collectLatest { (status, playing, _) ->
        if (status == PlayStatus.ERROR || status == PlayStatus.READY && !playing || started && !wanted && !playing) return@collectLatest
        delay(FROZEN_MS)
        decoder.pause()
        decoder.fail("Network timeout")
    }

    fun save() {
        val key = key ?: return
        val poster = poster ?: return
        val time = decoder.time.value
        val length = decoder.duration.value
        if (!started || length == 0.0 || !placed || decoder.status.value == PlayStatus.ERROR) return
        // The decoder has lost its place.
        if (position > 0 && time == 0.0) return
        app.library.update { it.withProgress(poster.saved(), found.episode, time, length, System.currentTimeMillis()) }
    }

    /** Files tell their tracks one at a time, so no match yet does not end the search. */
    private fun restoreAudio(tracks: List<EngineTrack>) {
        if (audioSettled || wantedAudio == null || tracks.size < 2) return
        val wanted = tracks.getOrNull(findAudio(tracks.map(::described), wantedAudio)) ?: return
        audioSettled = true
        if (tracks.find { it.selected }?.let { describeAudio(described(it)) } != describeAudio(described(wanted))) decoder.audio(wanted.id)
    }

    private fun described(track: EngineTrack) = AudioTrack(track.language, track.name)

    fun chooseAudio(track: EngineTrack) {
        audioSettled = true
        decoder.audio(track.id)
        remember { it.copy(audio = describeAudio(described(track))) }
    }

    private fun remember(change: (PlaybackChoice) -> PlaybackChoice) {
        if (page.title != 0L) app.playback.update { it.remember(progressKey(page.kind, page.title), change) }
    }

    fun rate(rate: Double) {
        decoder.rate(rate)
        if (page.kind == ContentType.SERIE) remember { it.copy(rate = rate) }
    }

    /** Only what the viewer picks counts: after a failure the player also goes down by itself. */
    fun rememberQuality(source: Source) {
        if (page.kind == ContentType.SERIE && source.quality.isNotEmpty() && !isTrailer(source)) remember { it.copy(quality = source.quality) }
    }

    private fun finish() {
        if (!started || decoder.duration.value == 0.0) return
        save()
        ended = true
        if (frame.sleep == Sleep.AtEnd) frame.sleep = Sleep.Off
        else if (found.next != null && app.settings.value.value.autoplayNext) countdown = 5
    }

    private fun leaveEnd() {
        ended = false
        countdown = null
    }

    fun seekTo(seconds: Double) {
        if (stays()) return
        leaveEnd()
        val length = decoder.duration.value
        position = maxOf(0.0, if (length > 0) minOf(seconds, length - 1) else seconds)
        decoder.seek(position)
    }

    /** The viewer hears why nothing moves. */
    private fun stays(): Boolean {
        if (decoder.movable) return false
        app.toaster.show("این فایل را نمی‌شود جلو یا عقب برد", Icons.ALERT)
        return true
    }

    fun seekBy(seconds: Int) {
        if (stays()) return
        leaveEnd()
        decoder.seekBy(seconds.toDouble())
        // The next try starts here, should the file fail before it gets there.
        position = decoder.time.value
    }

    fun toggle() = if (decoder.playing.value) pause() else play()

    fun play() {
        wanted = true
        if (ended && decoder.movable) seekTo(0.0)
        decoder.play()
    }

    fun pause() {
        wanted = false
        countdown = null
        decoder.pause()
    }

    /** The sleep timer has run out. */
    fun fallAsleep() {
        if (ended && countdown == null || !ended && !wanted) return
        pause()
        app.toaster.show("تایمر خواب پخش را متوقف کرد", Icons.MOON)
    }

    /** `automatic`: after a failure, without the viewer. */
    fun handOver(to: Source, automatic: Boolean = false): Attempt {
        val from = checkNotNull(attempt)
        val status = decoder.status.value
        // While a file loads, the last time it told can lie behind a jump of the viewer.
        val live = if (started && status != PlayStatus.ERROR && !automatic) decoder.time.value else 0.0
        // A trailer has nothing to do with the place and the sound of the film.
        val same = isTrailer(from.source) == isTrailer(to)
        val sound = decoder.audio.value.find { it.selected }.takeIf { audioSettled }
        return Attempt(
            to,
            failed = if (automatic) from.failed + from.source.url else emptyList(),
            position = if (!same) 0.0 else if (live > 0) live else position,
            playing = if (started && status == PlayStatus.READY && !automatic) decoder.playing.value else wanted,
            rate = decoder.rate.value,
            muted = decoder.muted.value,
            volume = decoder.volume,
            resumed = same && resumed,
            // Until the wanted sound is found, it stays the one to look for, not the default of the file.
            audio = if (!same) null else sound?.let { describeAudio(described(it)) } ?: wantedAudio,
        )
    }

    /** To go on from here later. */
    fun left(): Attempt? {
        val at = attempt?.let { handOver(it.source) } ?: return null
        return Attempt(
            at.source,
            position = if (ended) 0.0 else at.position,
            playing = false,
            rate = at.rate,
            muted = at.muted,
            volume = at.volume,
            // Asked, but not answered yet.
            resumed = resumed && resumeAt == null,
            audio = at.audio,
        )
    }

    /** For a report about a failure. */
    fun report(): String {
        val attempt = attempt ?: return ""
        return diagnostic("android", attempt.source, decoder.error.orEmpty(), attempt.failed.size + 1, position) + "\nreadyMs=${readyMs ?: "unknown"} stalls=$stalls"
    }
}

/** The player. `onTop`: false while it leaves the screen. */
@Composable
fun PlayerScreen(app: VisparApp, page: Page.Player, onTop: Boolean, links: Links) {
    // A phone goes to full screen by itself, however it is held at the moment.
    val phone = !window.isTv && minOf(window.width, window.height) < 700
    val frame = rememberSaveable(saver = Frame.Keeper) { Frame(phone, app.settings.value.value.videoFit) }
    KeepScreenOn(frame.watched && onTop)
    SystemBars(frame.full, onTop)
    val context = LocalContext.current
    val buttons = remember { MediaButtons(context) }
    DisposableEffect(Unit) { onDispose { buttons.release() } }
    LaunchedEffect(frame.sleep) {
        val sleep = frame.sleep as? Sleep.After ?: return@LaunchedEffect
        // In short steps: this clock goes on while the device sleeps, and a delay does not.
        while (true) delay((sleep.at - SystemClock.elapsedRealtime()).takeIf { it > 0 }?.coerceAtMost(5_000) ?: break)
        frame.sleep = Sleep.Off
        frame.film?.fallAsleep()
    }
    key(page) { Session(app, page, onTop, links, frame, buttons) }
}

/** A short pause or the change to another file does not let the screen go dark. */
@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    LaunchedEffect(on) {
        if (!on) delay(10_000)
        view.keepScreenOn = on
    }
    DisposableEffect(view) { onDispose { view.keepScreenOn = false } }
}

@Composable
private fun SystemBars(full: Boolean, onTop: Boolean) {
    val activity = LocalActivity.current ?: return
    val dark = colors.dark
    val tv = window.isTv
    val bars = remember(activity) { WindowCompat.getInsetsController(activity.window, activity.window.decorView) }
    if (onTop) {
        DisposableEffect(dark) {
            // Light on the black player, whatever the theme.
            bars.isAppearanceLightStatusBars = false
            onDispose { bars.isAppearanceLightStatusBars = !dark }
        }
    }
    if (onTop && full) {
        DisposableEffect(Unit) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.statusBars())
            if (!tv) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                bars.show(WindowInsetsCompat.Type.statusBars())
                if (!tv) activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }
}

/** Whether a screen reader is on. Followed, because it can be turned on over the player. */
@Composable
private fun screenReader(): Boolean {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(AccessibilityManager::class.java) }
    var on by remember { mutableStateOf(manager.isTouchExplorationEnabled) }
    DisposableEffect(manager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        manager.addTouchExplorationStateChangeListener(listener)
        onDispose { manager.removeTouchExplorationStateChangeListener(listener) }
    }
    return on
}

/** The file that was asked for. Opened without one, as from "continue watching", the usual one, once they are known. */
private fun firstAttempt(app: VisparApp, page: Page.Player, found: Resolved): Attempt? {
    val asked = page.url?.let { url -> found.sources.find { it.url == url } ?: Source(0, page.quality, "", url) }
    val source = asked ?: app.fileFor(page.kind, page.title, found.sources) ?: return null
    val rate = app.playback.value.value[progressKey(page.kind, page.title)]?.rate.takeIf { page.kind == ContentType.SERIE }
    return Attempt(source, rate = rate ?: 1.0)
}

/** One film or episode: looks up its files and plays one after the other until one works. */
@Composable
private fun Session(app: VisparApp, page: Page.Player, onTop: Boolean, links: Links, frame: Frame, buttons: MediaButtons) {
    // A link can lead to a file that belongs to no title.
    val title by remember { if (page.title == 0L) MutableStateFlow(Load.Done(null, 0)) else app.titles.of(page.key) }.collectAsState()
    val episode = page.kind == ContentType.SERIE && page.season != null && page.episode != null
    val seasons = if (episode) remember { app.seasons.of(page.title) }.collectAsState().value else null
    val kept = remember { app.library.value.value.find(page.kind, page.title)?.poster() }
    val poster = (title as? Load.Done)?.value ?: kept
    val numbers = format
    val found = remember(poster, seasons, numbers) {
        if (!episode) {
            Resolved(poster?.sources.orEmpty())
        } else {
            resolveEpisode(page.title, poster?.title ?: page.name, (seasons as? Load.Done)?.value.orEmpty(), page.season!!, page.episode!!, page.episodeId, numbers)
        }
    }
    val request = seasons ?: title

    var tries by remember { mutableIntStateOf(0) }
    val attempts = remember { arrayOf(frame.leftAt(page)) }
    val attempt = attempts[0] ?: firstAttempt(app, page, found).also { attempts[0] = it }
    val sources = remember(found.sources, attempt) { sortSources(found.sources).ifEmpty { listOfNotNull(attempt?.source) } }

    when {
        attempt == null && request is Load.Failed -> Column(
            Modifier.fillMaxSize().background(colors.bg),
            Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            Alignment.CenterHorizontally,
        ) {
            Box(Modifier.takesFocus().focusGroup()) {
                ErrorState(errorText(request.error), { if (episode) app.seasons.load(page.title) else app.titles.load(page.key) })
            }
            Button(links.back, text = "بازگشت", look = ButtonLook.SURFACE)
        }
        attempt == null && request is Load.Done -> if (page.season != null) {
            NotFound("این قسمت پیدا نشد", "شاید فهرست قسمت‌ها عوض شده باشد. از صفحه‌ی سریال انتخابش کنید.", links, Modifier.takesFocus())
        } else {
            NotFound("لینک پخش نامعتبر است", "دوباره از صفحه‌ی فیلم امتحان کنید.", links, Modifier.takesFocus())
        }
        else -> key(tries, attempt == null) {
            Stage(app, page, onTop, links, frame, buttons, poster, found, sources, request is Load.Loading, attempt) {
                attempts[0] = it
                tries++
            }
        }
    }
}

private val PERSIAN_FILE = Regex("\\.(fa|persian|per)\\.(srt|vtt)", RegexOption.IGNORE_CASE)

/** The picture and all that lies on it. Every attempt has a decoder of its own: nothing late from the last one can reach it. */
@Composable
private fun Stage(
    app: VisparApp,
    page: Page.Player,
    onTop: Boolean,
    links: Links,
    frame: Frame,
    buttons: MediaButtons,
    poster: Poster?,
    found: Resolved,
    sources: List<Source>,
    searching: Boolean,
    attempt: Attempt?,
    change: (Attempt) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tv = window.isTv
    val numbers = format
    val settings by app.settings.value.collectAsState()
    val skip = settings.skipSeconds
    val source = attempt?.source
    val small = inSmallWindow()
    /** On its way into the small window, or under something that lets it be seen. */
    var goesOn by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val foreground = lifecycle.currentStateAsState().value.isAtLeast(if (small || goesOn) Lifecycle.State.STARTED else Lifecycle.State.RESUMED)
    val active = onTop && foreground

    val engine = remember { attempt?.let { Engine(context, it.position, paused = !active || !it.playing, stream = containerOf(it.source) == "m3u8") } }
    val decoder = remember { engine?.decoder ?: Decoder(Silence) }
    val film = remember { Film(app, frame, page, attempt, decoder) }
    DisposableEffect(film) {
        frame.film = film
        onDispose {}
    }
    film.poster = poster
    film.found = found
    DisposableEffect(Unit) {
        if (engine != null && attempt != null) {
            decoder.mute(attempt.muted)
            decoder.volume(attempt.volume)
            decoder.rate(attempt.rate)
            engine.open(attempt.source.url)
        }
        onDispose {
            film.save()
            engine?.release()
        }
    }
    LaunchedEffect(Unit) { film.follow() }
    LaunchedEffect(active) { if (active && engine != null) film.watch() }
    LaunchedEffect(frame.fit) { engine?.fit(frame.fit) }

    val status by decoder.status.collectAsState()
    val playing by decoder.playing.collectAsState()
    val failed = status == PlayStatus.ERROR

    // Leaving the app shrinks a film that plays.
    val activity = LocalActivity.current
    val shrinks = remember { !tv && engine != null && activity != null && knowsSmallWindow(context) }
    // It can be turned off in the settings of Android, and then the film must stop at once.
    val allowed = remember(foreground) { shrinks && allowsSmallWindow(context) }
    val runs = allowed && onTop && (playing || status == PlayStatus.LOADING && film.wanted)
    val ratio = engine?.view?.ratio?.collectAsState()?.value ?: 0f
    LaunchedEffect(runs, ratio, small, window.width, window.height) {
        if (!shrinks) return@LaunchedEffect
        // Once the picture is in its place.
        withFrameNanos { }
        activity?.prepareSmallWindow(ratio, runs, engine?.view?.picture.takeIf { !small })
    }
    DisposableEffect(Unit) {
        // The next film says it again.
        onDispose { if (shrinks) activity?.prepareSmallWindow(0f, auto = false, null) }
    }
    val shrink by rememberUpdatedState {
        // Known before the pause that comes with it.
        goesOn = activity?.openSmallWindow(ratio, runs, engine?.view?.picture) == true
        goesOn
    }
    if (runs && Build.VERSION.SDK_INT < 31) DisposableEffect(activity) {
        val leaves = Runnable { shrink() }
        (activity as? ComponentActivity)?.addOnUserLeaveHintListener(leaves)
        onDispose { (activity as? ComponentActivity)?.removeOnUserLeaveHintListener(leaves) }
    }

    // It must not go on unseen, whatever took the viewer away. Android pauses the app before it says that the
    // window is a small one, and stops it at once when there is none.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        film.save()
        if (Build.VERSION.SDK_INT >= 31) goesOn = runs
        if (!goesOn && !small) decoder.pause()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { goesOn = false }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        goesOn = false
        film.save()
        decoder.pause()
    }
    if (onTop) DisposableEffect(Unit) { onDispose { decoder.pause() } }

    val watched = needsScreen(playing, loading = status == PlayStatus.LOADING, searching = source == null && searching, paused = !film.wanted, film.ended)
    LaunchedEffect(watched) { frame.watched = watched }

    // Subtitles.
    val files = remember { SubtitleFiles(app.http) }
    // The choice is kept for the episode, so it has to be known.
    val subtitles = if (engine == null || attempt == null || !film.placed && searching) null else remember(found.episode?.episodeId) {
        val key = subtitleKey(page.kind, page.title, found.episode?.episodeId)
        SubtitleSession(
            app.scope,
            attempt.source,
            decoder,
            app.settings.value.value,
            app.subtitles.value.value[key] ?: SubtitleChoice(),
            { choose -> if (key != null) app.subtitles.update { it.rememberSubtitle(key, choose) } },
            files::load,
            retrying(files.ranges(attempt.source.url)),
            Dispatchers.Default.limitedParallelism(1),
        )
    }
    if (subtitles != null) DisposableEffect(subtitles) { onDispose { subtitles.close() } }
    val shown = subtitles?.view?.collectAsState()?.value ?: remember { SubtitleView() }
    // Lines that the page draws are shifted here, and the others by the engine.
    val delayed = if (shown.cues.isEmpty()) shown.shiftMs else 0
    LaunchedEffect(delayed) { engine?.subtitleDelay(delayed) }
    val spoken = shown.tracks.find { it.id == shown.active }
    val subtitleLabel = when {
        !shown.on -> "خاموش"
        spoken?.isPersian == true || shown.file?.let(PERSIAN_FILE::containsMatchIn) == true -> "فارسی"
        else -> "روشن"
    }

    // Which controls are there.
    var visible by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf<PlayerMenu?>(null) }
    var scrubbing by remember { mutableStateOf(false) }
    /** On a TV, left and right over the bare picture seek, and the time bar then has the remote. */
    var seekFirst by remember { mutableStateOf(false) }
    var seekFocused by remember { mutableStateOf(false) }
    var pokes by remember { mutableIntStateOf(0) }
    val reader = screenReader()
    val poke: () -> Unit = {
        visible = true
        pokes++
    }
    LaunchedEffect(small) { if (small) menu = null else poke() }
    LaunchedEffect(pokes, playing, menu, scrubbing, reader) {
        visible = true
        delay(hideDelay(playing, menu != null || scrubbing, tv, reader)?.toLong() ?: return@LaunchedEffect)
        visible = false
        seekFocused = false
        seekFirst = false
    }

    // What happens by itself.
    val retry = if (failed && source != null) recovery(source, sources, attempt.failed, decoder.error.orEmpty()) else null
    LaunchedEffect(retry, active) {
        if (retry == null || !active) return@LaunchedEffect
        delay(1500)
        change(film.handOver(retry, automatic = true))
    }
    LaunchedEffect(active, status, film.placed, film.key) {
        if (!active || status != PlayStatus.READY || film.resumed || !film.placed) return@LaunchedEffect
        val key = film.key ?: return@LaunchedEffect
        film.resumed = true
        if (!decoder.movable) return@LaunchedEffect
        val last = app.library.value.value.progress[key]?.takeIf { it.resumable } ?: return@LaunchedEffect
        // Nobody could answer in the small window, and the place would be lost.
        if (app.settings.value.value.autoResume || small) {
            film.seekTo(last.position)
            app.toaster.show("ادامه از ${numbers.clock(last.position)}", Icons.HISTORY)
        } else {
            film.resumeAt = last.position
        }
    }
    LaunchedEffect(film.resumeAt) {
        if (film.resumeAt == null) return@LaunchedEffect
        // The remote needs longer to get to the buttons.
        delay(if (tv) 15_000 else 9_000)
        film.resumeAt = null
    }
    val goNext = {
        val next = found.next
        val file = next?.let { app.fileFor(page.kind, page.title, it.sources) }
        if (next != null && file != null) links.playHere(file, next.context) else app.toaster.show("برای قسمت بعد لینکی ثبت نشده", Icons.ALERT)
    }
    if (active && engine != null) {
        val onward by rememberUpdatedState(goNext)
        val jump by rememberUpdatedState(skip)
        DisposableEffect(buttons) {
            buttons.give(object : Remote {
                override fun play() {
                    // The page may not know yet that the screen has gone dark.
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) film.play()
                }

                override fun pause() = film.pause()
                override fun seekTo(seconds: Double) = film.seekTo(seconds)
                override fun skip(side: Int) = film.seekBy(side * jump)
                override fun next() = onward()
            })
            onDispose { buttons.give(null) }
        }
        val name = poster?.title ?: page.name
        LaunchedEffect(name, found) {
            val state = combine(decoder.playing, decoder.status, snapshotFlow { film.wanted }) { plays, status, wanted ->
                val waiting = status == PlayStatus.LOADING
                (if (waiting) wanted else plays) to waiting
            }
            combine(state, decoder.time, decoder.duration, decoder.rate) { (plays, waiting), time, length, rate ->
                Told(name.ifEmpty { "ویسپار" }, found.subtitle, plays, waiting, time, length, rate, decoder.movable, found.next != null)
            }.collect(buttons::tell)
        }
    }
    LaunchedEffect(film.countdown, active) {
        val left = film.countdown ?: return@LaunchedEffect
        if (!active) return@LaunchedEffect
        delay(1000)
        film.countdown = if (left > 1) left - 1 else null
        if (left <= 1) goNext()
    }

    val step = backStep(menu != null, visible && !reader, playing, film.ended, tv)
    BackHandler(onTop && step != null) { if (step == BackStep.CLOSE_MENU) menu = null else visible = false }

    // Two taps on one side jump; a single one is known only after a moment.
    var flash by remember { mutableStateOf<Boolean?>(null) }
    var lastTap by remember { mutableStateOf<Pair<Long, Boolean>?>(null) }
    val tap by rememberUpdatedState { right: Boolean ->
        val now = SystemClock.uptimeMillis()
        val last = lastTap
        if (last != null && now - last.first < 280 && last.second == right) {
            lastTap = null
            film.seekBy(if (right) skip else -skip)
            poke()
            flash = right
            scope.launch {
                delay(450)
                flash = null
            }
        } else {
            val mine = now to right
            lastTap = mine
            scope.launch {
                delay(290)
                if (lastTap !== mine) return@launch
                lastTap = null
                if (menu != null) menu = null else if (visible && playing && !reader) visible = false else poke()
            }
        }
    }

    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val sizes = run {
        val (top, bottom) = bars.calculateTopPadding() to bars.calculateBottomPadding()
        val side = maxOf(bars.calculateLeftPadding(LayoutDirection.Ltr), bars.calculateRightPadding(LayoutDirection.Ltr), window.gutter.dp)
        val big = tv || window.isWide
        val short = window.height.dp - top - bottom < 440.dp
        val edge = if (big) 24.dp else if (short) 6.dp else 14.dp
        PlayerSizes(
            tv, big, short,
            compact = window.width.dp - side * 2 < (if (tv) 690.dp else 565.dp),
            side,
            maxOf(top, if (tv) 32.dp else edge),
            maxOf(bottom, if (tv) 36.dp else edge),
            window.width,
            window.height,
        )
    }

    // The remote of a TV. Keys that were used here are kept from the controls until they are let go.
    val held = remember { HashSet<Key>() }
    fun remote(key: Key, again: Boolean): Boolean {
        val asking = film.resumeAt != null
        // So do those of the page about a failure.
        if (failed && retry == null) return false
        val side = when (key) {
            Key.DirectionLeft -> -1
            Key.DirectionRight -> 1
            else -> 0
        }
        val select = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
        val moves = side != 0 || select || key == Key.DirectionUp || key == Key.DirectionDown || key == Key.Menu
        when {
            key == Key.MediaPlayPause || key == Key.MediaPlay || key == Key.MediaPause -> {
                if (!asking && !again) if (key == Key.MediaPlay) film.play() else if (key == Key.MediaPause) film.pause() else film.toggle()
                return true
            }
            // Its buttons have the remote.
            asking -> return false
            key == Key.MediaRewind || key == Key.MediaFastForward -> film.seekBy(if (key == Key.MediaRewind) -skip * 2 else skip * 2)
            !visible && menu == null && !film.ended && moves -> {
                if (side != 0) film.seekBy(side * skip) else if (select && !again) film.toggle()
                seekFirst = side != 0
            }
            visible && seekFocused && menu == null && side != 0 -> film.seekBy(side * skip)
            else -> {
                if (moves) poke()
                return false
            }
        }
        poke()
        return true
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
            when {
                !tv -> false
                it.type == KeyEventType.KeyDown -> remote(it.key, it.nativeKeyEvent.repeatCount > 0).also { used -> if (used) held += it.key }
                else -> held.remove(it.key)
            }
        },
    ) {
        if (engine != null) AndroidView({ engine.view }, Modifier.fillMaxSize())
        if (!shown.cues.isEmpty()) {
            SubtitleLines(shown.cues, decoder, shown.shiftMs, settings.subtitleSize, settings.subtitleBackground, if (small) 6.dp else sizes.bottom + (96 + liftBy(settings.subtitleLift, sizes.height)).dp, small)
        }
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { tap(it.x > size.width / 2) } })
        flash?.let { SkipFlash(it, skip) }

        if (retry != null || status == PlayStatus.LOADING && (!visible || small)) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Wheel(colors.accent, large = true)
                if (retry != null && !small) Txt(if (retry.url == source?.url) "تلاش دوباره برای اتصال…" else "تغییر کیفیت به ${shortQuality(retry.quality)}", color = Color.White)
            }
        }
        // A key goes to what has the remote. Without the controls nothing would, and it would be lost.
        if (tv && menu == null && film.resumeAt == null && !film.ended && (retry != null || !visible && !failed)) Box(Modifier.size(1.dp).takesFocus().focusable())

        if (small) {
            // Nothing in it can be touched: Android puts its own buttons over it.
            if (failed && retry == null) Txt("پخش نشد", Modifier.align(Alignment.Center), color = Color.White)
            return@Box
        }

        val open = menu
        if (visible && open == null && !failed && !film.ended) {
            PlayerControls(
                decoder,
                sizes,
                poster?.title ?: page.name,
                found.subtitle,
                source?.let { s -> shortQuality(s.quality).take(10).ifEmpty { if (containerOf(s) == "m3u8") "خودکار" else "کیفیت" } },
                subtitleLabel,
                shown.on,
                skip,
                frame.full,
                seekFirst,
                quiet = film.resumeAt != null,
                PlayerActions(
                    close = links.back,
                    more = { menu = PlayerMenu.MORE },
                    toggle = {
                        film.toggle()
                        poke()
                    },
                    seekBy = {
                        film.seekBy(it)
                        poke()
                    },
                    seekTo = film::seekTo,
                    scrubbing = { scrubbing = it },
                    seekFocused = { seekFocused = it },
                    next = goNext.takeIf { found.next != null },
                    speed = { menu = PlayerMenu.SPEED },
                    quality = { menu = PlayerMenu.QUALITY },
                    subtitles = { menu = PlayerMenu.SUBTITLES },
                    full = { frame.full = !frame.full },
                ),
            )
        }

        val here = PlayContext(page.kind, page.title, poster?.title ?: page.name, page.season, page.episode)
        fun otherPlayer() {
            // Also while it still loads: it must not begin over the other app.
            film.pause()
            if (source != null) links.playWith(source, here, false)
        }
        if (open != null) MenuPanel(open, sizes, { menu = null }) {
            when (open) {
                PlayerMenu.SPEED -> SpeedRows(decoder) {
                    film.rate(it)
                    menu = null
                }
                PlayerMenu.QUALITY -> QualityRows(sources, source) {
                    film.rememberQuality(it)
                    if (it.url == source?.url) menu = null else change(film.handOver(it))
                }
                PlayerMenu.SUBTITLES -> SubtitleRows(
                    shown,
                    source,
                    settings,
                    SubtitleActions(
                        off = {
                            subtitles?.turnOff()
                            menu = null
                        },
                        select = {
                            subtitles?.select(it)
                            menu = null
                        },
                        on = {
                            subtitles?.turnOn()
                            menu = null
                        },
                        paste = {
                            menu = null
                            scope.launch { if (subtitles != null) pasteSubtitle(context, app, subtitles) }
                        },
                        shift = { subtitles?.shift(it) },
                        lift = { lift -> app.settings.update { it.copy(subtitleLift = lift) } },
                        look = { menu = PlayerMenu.LOOK },
                        close = { menu = null },
                    ),
                )
                PlayerMenu.SLEEP -> SleepRows(frame.sleep, page.kind == ContentType.SERIE) {
                    frame.sleep = it
                    menu = null
                }
                PlayerMenu.LOOK -> LookRows(settings, app.settings::update) { menu = PlayerMenu.SUBTITLES }
                PlayerMenu.MORE -> MoreRows(
                    decoder,
                    source,
                    frame.fit,
                    frame.sleep,
                    page.kind == ContentType.SERIE,
                    MoreActions(
                        fit = { frame.fit = it },
                        audio = {
                            film.chooseAudio(it)
                            menu = null
                        },
                        sleep = { menu = PlayerMenu.SLEEP },
                        shrink = {
                            menu = null
                            if (!shrink()) app.toaster.show("پنجره‌ی کوچک در تنظیمات دستگاه برای ویسپار خاموش است", Icons.ALERT)
                        }.takeIf { shrinks },
                        otherPlayer = {
                            menu = null
                            otherPlayer()
                        },
                        download = {
                            menu = null
                            if (source != null) links.download(source, here.title, true)
                        },
                        copyLink = {
                            menu = null
                            if (source != null) {
                                if (copy(context, source.url)) app.toaster.show("لینک کپی شد", Icons.CHECK) else app.toaster.show("کپی لینک ممکن نشد", Icons.ALERT)
                            }
                        },
                    ),
                )
            }
        }

        film.resumeAt?.let { at ->
            ResumePrompt(at, sizes, {
                film.seekTo(at)
                film.resumeAt = null
            }) { film.resumeAt = null }
        }

        if (failed && source != null && retry == null) {
            val report = remember { film.report() }
            val other = alternatives(source, sources, emptyList()).firstOrNull()
            PlaybackFailed(
                explainPlaybackError(decoder.error),
                report,
                sizes,
                onRetry = { change(film.handOver(source)) },
                other = other?.let { it.quality to { change(film.handOver(it)) } },
                onOtherPlayer = ::otherPlayer,
                onCopy = { if (copy(context, report)) app.toaster.show("جزئیات خطا کپی شد", Icons.CHECK) else app.toaster.show("کپی جزئیات ممکن نشد", Icons.ALERT) },
                onBack = links.back,
            )
        }
        if (film.ended) PlaybackEnded(found.next?.label, film.countdown, goNext, { film.countdown = null }, film::toggle, links.back)
    }
}

/** Opens the subtitle whose link is on the clipboard. */
private suspend fun pasteSubtitle(context: Context, app: VisparApp, subtitles: SubtitleSession) {
    val text = withContext(Dispatchers.IO) { paste(context) } ?: return app.toaster.show("دسترسی به کلیپ‌بورد داده نشد", Icons.ALERT)
    val link = subtitleLink(text)?.toHttpUrlOrNull() ?: return app.toaster.show("در کلیپ‌بورد لینک زیرنویس پیدا نشد", Icons.ALERT)
    app.toaster.show("در حال بارگذاری زیرنویس…", Icons.SUBTITLES)
    if (subtitles.open(link.toString())) app.toaster.show("زیرنویس اضافه شد", Icons.CHECK) else app.toaster.show("این لینک زیرنویس قابل خواندن نبود", Icons.ALERT)
}
