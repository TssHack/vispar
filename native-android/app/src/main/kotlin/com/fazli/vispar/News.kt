package com.fazli.vispar

import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Format
import com.fazli.vispar.core.KeyValueStore
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.SavedPoster
import com.fazli.vispar.core.SeenTitles
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.Stored
import com.fazli.vispar.core.diffEpisodes
import com.fazli.vispar.core.pickSeries
import com.fazli.vispar.core.readSeenTitles
import com.fazli.vispar.core.remember
import com.fazli.vispar.data.Catalogue
import com.fazli.vispar.data.CatalogueError
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val MIN_GAP = 30 * 60_000L
private const val KEEP = 80

/** At most this many new series are looked up at a time. */
private const val MAX_LOOKUPS = 6

/**
 * Tells about new titles, and about new episodes of the series in the list and in the history. While Android does
 * not let the app notify, nothing is taken as seen: what arrives meanwhile is still announced later.
 */
class News(private val app: VisparApp, private val catalogue: Catalogue, storage: KeyValueStore) {
    val seen = Stored("vispar.notify", SeenTitles(), storage, app.scope, ::readSeenTitles) { it, _ -> StoreJson.encodeToJsonElement(SeenTitles.serializer(), it) }

    /** Two looks at once would announce the same titles twice. */
    private val titles = Mutex()
    private val episodes = Mutex()

    private val numbers get() = Format(latin = app.settings.value.value.digits == "en")

    suspend fun look() {
        if (app.isTv) return
        coroutineScope {
            launch { lookForTitles() }
            launch { lookForEpisodes() }
        }
    }

    private suspend fun ready(): Boolean {
        app.settings.load()
        return seen.load() && app.notifier.allowed
    }

    /** How many episodes can be watched, or null when that cannot be read now. */
    private suspend fun count(series: Long): Int? = try {
        catalogue.seasons(series).sumOf { it.episodes.size }
    } catch (_: CatalogueError) {
        null
    }

    /** The newest films and series. The very first look only records them. */
    suspend fun lookForTitles(force: Boolean = false) = titles.withLock {
        if (!ready() || !app.settings.value.value.notifyNewContent) return@withLock
        val known = seen.value.value
        if (!force && System.currentTimeMillis() - known.lastCheck < MIN_GAP) return@withLock
        val (movies, series) = try {
            coroutineScope { listOf(ContentType.MOVIE, ContentType.SERIE).map { async { catalogue.page(it, 0) } }.awaitAll() }
        } catch (_: CatalogueError) {
            return@withLock
        }
        val newMovies = movies.filter { it.id !in known.movie }
        val newSeries = series.filter { it.id !in known.serie }
        // The list can name a series before any of its episodes is there.
        val ready = if (!known.seeded) emptyList() else coroutineScope { newSeries.take(MAX_LOOKUPS).map { async { it.takeIf { (count(it.id) ?: 0) > 0 } } }.awaitAll().filterNotNull() }
        // From here on nothing waits: stopped in between, these titles would never be told about.
        seen.update { s ->
            s.copy(
                movie = remember(known.movie, movies.map { it.id }, KEEP),
                serie = remember(known.serie, series.map { it.id }, KEEP),
                lastCheck = System.currentTimeMillis(),
                seeded = true,
            )
        }
        if (!known.seeded) return@withLock
        val lead = (if (newMovies.size >= ready.size) newMovies else ready).firstOrNull() ?: return@withLock
        val what = listOfNotNull(
            newMovies.size.takeIf { it > 0 }?.let { "${numbers.num(it)} فیلم" },
            ready.size.takeIf { it > 0 }?.let { "${numbers.num(it)} سریال" },
        )
        app.notifier.show(Kind.NEWS, "${what.joinToString(" و ")} جدید در ویسپار", (newMovies + ready).take(3).joinToString("، ") { it.title }, page(lead))
    }

    /** A few series at a time. The first look at each only records how many episodes it has. */
    suspend fun lookForEpisodes(force: Boolean = false) = episodes.withLock {
        if (!ready() || !app.library.load() || !app.settings.value.value.notifyEpisodes) return@withLock
        val known = seen.value.value
        if (!force && System.currentTimeMillis() - known.lastEpisodeCheck < MIN_GAP) return@withLock
        val names = LinkedHashMap<Long, String>()
        val activity = LinkedHashMap<Long, Long>()
        fun add(poster: SavedPoster, at: Long) {
            if (poster.type != ContentType.SERIE) return
            names.putIfAbsent(poster.id, poster.title)
            activity[poster.id] = maxOf(activity[poster.id] ?: 0, at)
        }
        val library = app.library.value.value
        library.favorites.forEach { add(it.poster, it.addedAt) }
        library.progress.values.forEach { add(it.poster, it.updatedAt) }
        val watched = pickSeries(activity, known.episodeChecks)
        if (watched.isEmpty()) return@withLock
        val counts = coroutineScope { watched.map { async { it to count(it) } }.awaitAll() }.mapNotNull { (id, n) -> n?.let { id to it } }.toMap()
        // Offline nobody had a turn, and the next look must not wait.
        if (counts.isEmpty()) return@withLock
        val (fresh, next) = diffEpisodes(known.episodes, counts)
        val now = System.currentTimeMillis()
        // A series that cannot be read gives its place to the next one.
        val turns = watched.associate { "$it" to now }
        seen.update { it.copy(episodes = next, lastEpisodeCheck = now, episodeChecks = (known.episodeChecks + turns).filterKeys { id -> id.toLongOrNull() in names }) }
        fresh.forEachIndexed { i, one ->
            app.notifier.show(
                Kind.EPISODES,
                "قسمت جدید «${names[one.id] ?: "سریال"}»",
                "${numbers.num(one.added)} قسمت جدید اضافه شد؛ حالا ${numbers.num(one.total)} قسمت دارد.",
                "/series/${one.id}",
                // One of them is enough to be noticed.
                quiet = i > 0,
            )
        }
    }

    private fun page(poster: Poster) = "/${if (poster.type == ContentType.MOVIE) "movie" else "series"}/${poster.id}"
}
