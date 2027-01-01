package com.fazli.vispar

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Library
import com.fazli.vispar.core.NetStatus
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Season
import com.fazli.vispar.core.SearchText
import com.fazli.vispar.core.TitleKey
import com.fazli.vispar.core.Settings
import com.fazli.vispar.core.Source
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.Stored
import com.fazli.vispar.core.endpointsFor
import com.fazli.vispar.core.addRecent
import com.fazli.vispar.core.find
import com.fazli.vispar.core.lookUp
import com.fazli.vispar.core.pickSource
import com.fazli.vispar.core.progressKey
import com.fazli.vispar.core.readPlaybackChoices
import com.fazli.vispar.core.readRecent
import com.fazli.vispar.core.searchCatalog
import com.fazli.vispar.core.writePlaybackChoices
import com.fazli.vispar.core.writeRecent
import com.fazli.vispar.core.readLibrary
import com.fazli.vispar.core.readSettings
import com.fazli.vispar.core.readSubtitleChoices
import com.fazli.vispar.core.writeSettings
import com.fazli.vispar.core.writeSubtitleChoices
import com.fazli.vispar.data.Answers
import com.fazli.vispar.data.Catalogue
import com.fazli.vispar.data.PagedList
import com.fazli.vispar.ui.Toaster
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

const val PUBLIC_API = "https://cdnd.ehsanjs.ir/api"
private const val THEME = "vispar.theme"

/** What lives as long as the app: the store, the lists, and the connection. */
class VisparApp : Application(), SingletonImageLoader.Factory {
    /** Something unexpected in work behind the pages is written down, and the viewer goes on. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + CoroutineExceptionHandler { _, error -> Log.e("Vispar", "background work failed", error) })
    val crashes by lazy { Crashes(this) }

    /**
     * The requests to one server share a connection. One that died without a word (another network, a VPN) would
     * swallow them all, because only whole calls have a time limit here: the pings find it, and a new one takes over.
     */
    val http by lazy {
        OkHttpClient.Builder()
            .pingInterval(10, TimeUnit.SECONDS)
            // Those that wait for a connection must not keep the others from starting.
            .dispatcher(Dispatcher().apply { maxRequestsPerHost = 24 })
            .build()
    }

    /** A queue of their own: only five requests at a time go to one host, and a page must not wait behind its pictures. */
    private val pictures by lazy {
        // On a slow connection an answer to a ping waits behind the pictures. They have a limit for silence of their own.
        http.newBuilder().pingInterval(0, TimeUnit.SECONDS).dispatcher(Dispatcher()).build()
    }
    private val storage by lazy { RkStorage(this) }

    val settings by lazy { Stored("vispar.prefs", Settings(), storage, scope, ::readSettings, ::writeSettings) }
    val library by lazy { Stored("vispar.library", Library(), storage, scope, ::readLibrary, ::writeLibrary) }

    /** The sound, speed and quality chosen for a title. */
    val playback by lazy { Stored("vispar.playback", emptyMap(), storage, scope, ::readPlaybackChoices) { all, _ -> writePlaybackChoices(all) } }

    /** The subtitle chosen for a film or an episode. */
    val subtitles by lazy { Stored("vispar.subtitles", emptyMap(), storage, scope, ::readSubtitleChoices) { all, _ -> writeSubtitleChoices(all) } }

    /** The usual file of a title: like the one picked by hand for it, or else the quality of the settings. */
    fun fileFor(type: ContentType, id: Long, sources: List<Source>): Source? =
        pickSource(sources, settings.value.value.defaultQuality, playback.value.value[progressKey(type, id)]?.quality)

    /** What was searched for lately. */
    val recent by lazy { Stored("vispar.recent", emptyList(), storage, scope, ::readRecent) { list, _ -> writeRecent(list) } }

    private var remembering: Job? = null

    /**
     * Remembers a search once it has sat still for a moment and found something, so half-typed words never land
     * in the list; null when that is not so (yet). Opening a title right away does not stop it.
     */
    fun rememberSoon(search: String?) {
        remembering?.cancel()
        remembering = search?.let {
            scope.launch {
                delay(1500)
                rememberSearch(it)
            }
        }
    }

    fun rememberSearch(search: String) = recent.update { addRecent(it, search) }

    private val endpoints = endpointsFor(BuildConfig.API_BASE, BuildConfig.API_KEY, PUBLIC_API)
    val connection by lazy { Connection(scope, http, endpoints) }
    private val catalogue by lazy { Catalogue(http, endpoints) { connection.report() } }
    val movies by lazy { PagedList(ContentType.MOVIE, catalogue, scope) }
    val series by lazy { PagedList(ContentType.SERIE, catalogue, scope) }

    /** One title. What a list or the search has read is there at once, and so is what the library keeps. */
    val titles by lazy {
        Answers<TitleKey, Poster?>(scope, ready = { (type, id) ->
            // A film without files cannot be played: those of a restored backup are looked up.
            found(type, id)?.takeIf { type == ContentType.SERIE || it.sources.isNotEmpty() }
        }) { (type, id, name) -> lookUp(type, id, found(type, id)?.title ?: name, { catalogue.search(it) }, { catalogue.page(type, it) }) }
    }
    val searches by lazy {
        Answers<SearchText, List<Poster>>(scope, freshMs = 60_000L) { text ->
            val known = catalogue.known.toList()
            // Comparing the words with everything the app knows takes a while on a slow TV.
            withContext(Dispatchers.Default) {
                searchCatalog(text.raw, { known }) { words, extra -> withContext(Dispatchers.Main.immediate) { catalogue.search(words, extra) } }
            }
        }
    }
    val seasons by lazy { Answers<Long, List<Season>>(scope, freshMs = 10 * 60_000L) { catalogue.seasons(it) } }
    val known: Collection<Poster> get() = catalogue.known

    private fun found(type: ContentType, id: Long): Poster? = catalogue.known(type, id) ?: library.value.value.find(type, id)?.poster()

    val toaster = Toaster()

    val notifier by lazy { Notifier(this, isTv) }
    val notices by lazy { Notices(this, storage) }
    val news by lazy { News(this, catalogue, storage) }
    val updates by lazy { Updates(this, storage) }
    val start = Start(this)

    /** Whether the viewer sees the app. */
    var inFront = false
        private set

    /** Follows what is new while the app is in front: as soon as the server answers, and every half hour. */
    suspend fun watch() {
        inFront = true
        try {
            connection.value.first { it.status == NetStatus.ONLINE }
            while (true) {
                lookForNews()
                delay(30 * 60_000L)
            }
        } finally {
            inFront = false
        }
    }

    /** Started by Android now and then, with nobody watching. */
    suspend fun lookWhileClosed() {
        notices.look()
        news.look()
        // The open app shows a sheet.
        if (!inFront) updates.announce()
        save()
    }

    private fun lookForNews(online: Boolean = false) {
        scope.launch { notices.look() }
        scope.launch { news.look() }
        updates.look(online)
    }

    val isTv by lazy { (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION }

    /** The connection is back: what failed without it is read again. */
    fun askAgain() {
        movies.online()
        series.online()
        titles.online()
        seasons.online()
        searches.online()
    }

    /** A TV that wakes up is back before its network is. */
    override fun onCreate() {
        super.onCreate()
        crashes.watch()
        if (!isTv) NewsJob.plan(this)
        val network = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch {
                    connection.check(quiet = true)
                    askAgain()
                    if (inFront && start.value.value.over) lookForNews(online = true)
                }
            }
        }
        // A few devices refuse this. The connection is still checked whenever the viewer comes back.
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network) }
    }

    private val writingTheme = Mutex()
    private val themeState = MutableStateFlow<String?>(null)

    /** system, dark or light; null until it was read. */
    val theme = themeState.asStateFlow()

    /** The theme is stored as a plain word, not as JSON, and apart from the settings. */
    suspend fun loadTheme() {
        val saved = runCatching { storage.get(THEME) }.getOrNull()?.takeIf { it == "dark" || it == "light" } ?: "system"
        themeState.compareAndSet(null, saved)
    }

    fun setTheme(theme: String) {
        themeState.value = theme
        // One after the other, each with the newest choice, so that quick taps cannot end on an older one.
        scope.launch { writingTheme.withLock { runCatching { storage.set(THEME, themeState.value ?: theme) } } }
    }

    /** The app may be ended at any time once it is out of sight. */
    fun saveNow() {
        scope.launch { save() }
    }

    private suspend fun save() {
        settings.flush()
        library.flush()
        recent.flush()
        playback.flush()
        subtitles.flush()
        notices.seen.flush()
        news.seen.flush()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { pictures })) }
        .crossfade(200)
        .build()

    private fun writeLibrary(library: Library, @Suppress("UNUSED_PARAMETER") stored: JsonElement?): JsonElement = StoreJson.encodeToJsonElement(Library.serializer(), library)
}
