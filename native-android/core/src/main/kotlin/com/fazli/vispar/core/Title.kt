package com.fazli.vispar.core

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable

/** The sizes of a film or series page, in dp. */
@Serializable
data class TitleMetrics(
    /** Height of the picture behind the top of the page. */
    val backdrop: Int,
    /** Width of the poster. */
    val poster: Int,
    /** Episodes beside each other. */
    val columns: Int,
    /** Width of an episode, or null when it fills the line. */
    val episode: Double?,
    /** Width of an episode's picture. */
    val art: Int,
)

fun titleMetrics(l: WindowLayout): TitleMetrics {
    val big = l.isWide || l.isTv
    val room = l.width - l.gutter * 2
    val several = big || l.width >= 700
    val columns = if (!several) 1 else if (l.isTv) 2 else max(2, floor((room + 14) / (440.0 + 14)).toInt())
    return TitleMetrics(
        backdrop = if (l.isTv) 460 else if (l.isWide) round(min(640.0, max(460.0, l.width * 0.24))) else 340,
        poster = if (big) 220 else 108,
        columns = columns,
        episode = if (!several) null else if (l.isTv) min(560.0, (room - 16) / 2.0) else floor((room - 14 * (columns - 1)) / columns.toDouble()),
        art = if (l.width < 400) 112 else 136,
    )
}

/** Same type, sharing a genre: most genres in common first, then the best rated. */
fun similarTo(poster: Poster, known: Collection<Poster>): List<Poster> {
    val titles = poster.genres.map { it.title }.toSet()
    return known.filter { it.type == poster.type && it.id != poster.id }
        .map { p -> p to p.genres.count { it.title in titles } }
        .filter { it.second > 0 }
        .sortedWith(compareByDescending<Pair<Poster, Int>> { it.second }.thenByDescending { it.first.imdb })
        .take(16)
        .map { it.first }
}

/**
 * Finds one title, which the server cannot be asked for by its number. The lists only reach the newest
 * titles, so a saved name is searched for first; the list pages are the only way for a bare link.
 */
suspend fun lookUp(type: ContentType, id: Long, title: String?, search: suspend (String) -> List<Poster>, list: suspend (Int) -> List<Poster>, maxPages: Int = 10): Poster? {
    var searchError: Exception? = null
    if (!title?.jsTrim().isNullOrEmpty()) {
        try {
            // Films and series are numbered separately, so the number alone can name a different title.
            search(title.orEmpty()).find { it.type == type && it.id == id }?.let { return it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            searchError = e
        }
    }
    for (page in 0 until maxPages) {
        val items = list(page)
        items.find { it.id == id }?.let { return it }
        if (items.isEmpty()) break
    }
    // Without the search the title may still exist further back than the pages read here.
    searchError?.let { throw it }
    return null
}

/** What a title is found by. `name`: as the page before had it, for when nothing else in the app knows it. */
data class TitleKey(val type: ContentType, val id: Long, val name: String)

/** What the player needs to find the files, the next episode and the place to save the progress. */
data class PlayContext(val type: ContentType, val id: Long, val title: String, val season: Int? = null, val episode: Int? = null)
