package com.fazli.vispar

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.net.ConnectivityManager
import android.net.Network
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Library
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Season
import com.fazli.vispar.core.SearchText
import com.fazli.vispar.core.TitleKey
import com.fazli.vispar.core.Settings
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.Stored
import com.fazli.vispar.core.endpointsFor
import com.fazli.vispar.core.find
import com.fazli.vispar.core.lookUp
import com.fazli.vispar.core.readRecent
import com.fazli.vispar.core.searchCatalog
import com.fazli.vispar.core.writeRecent
import com.fazli.vispar.core.readLibrary
import com.fazli.vispar.core.readSettings
import com.fazli.vispar.core.writeSettings
import com.fazli.vispar.data.Answers
import com.fazli.vispar.data.Catalogue
import com.fazli.vispar.data.PagedList
import com.fazli.vispar.ui.Toaster
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient

private const val PUBLIC_API = "https://cdnd.ehsanjs.ir/api"

/** What lives as long as the app: the store, the lists, and the connection. */
class VisparApp : Application(), SingletonImageLoader.Factory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val http by lazy { OkHttpClient() }
    private val storage by lazy { RkStorage(this) }

    val settings by lazy { Stored("vispar.prefs", Settings(), storage, scope, ::readSettings, ::writeSettings) }
    val library by lazy { Stored("vispar.library", Library(), storage, scope, ::readLibrary, ::writeLibrary) }

    /** What was searched for lately. */
    val recent by lazy { Stored("vispar.recent", emptyList(), storage, scope, ::readRecent) { list, _ -> writeRecent(list) } }

    private val catalogue by lazy { Catalogue(http, endpointsFor(BuildConfig.API_BASE, BuildConfig.API_KEY, PUBLIC_API)) }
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
        Answers<SearchText, List<Poster>>(scope, freshMs = 60_000L) { text -> searchCatalog(text.raw, { catalogue.known.toList() }, catalogue::search) }
    }
    val seasons by lazy { Answers<Long, List<Season>>(scope, freshMs = 10 * 60_000L) { catalogue.seasons(it) } }
    val known: Collection<Poster> get() = catalogue.known

    private fun found(type: ContentType, id: Long): Poster? = catalogue.known(type, id) ?: library.value.value.find(type, id)?.poster()

    val toaster = Toaster()

    val isTv by lazy { (getSystemService(Context.UI_MODE_SERVICE) as UiModeManager).currentModeType == Configuration.UI_MODE_TYPE_TELEVISION }

    /** A TV that wakes up is back before its network is. */
    override fun onCreate() {
        super.onCreate()
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch {
                    movies.online()
                    series.online()
                    titles.online()
                    seasons.online()
                    searches.online()
                }
            }
        })
    }

    /** The theme is stored as a plain word, not as JSON, and apart from the settings. */
    suspend fun themePreference(): String = runCatching { storage.get("vispar.theme") }.getOrNull()?.takeIf { it == "dark" || it == "light" } ?: "system"

    /** The app may be ended at any time once it is out of sight. */
    fun saveNow() {
        scope.launch {
            settings.flush()
            library.flush()
            recent.flush()
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
        .crossfade(200)
        .build()

    private fun writeLibrary(library: Library, @Suppress("UNUSED_PARAMETER") stored: JsonElement?): JsonElement = StoreJson.encodeToJsonElement(Library.serializer(), library)
}
