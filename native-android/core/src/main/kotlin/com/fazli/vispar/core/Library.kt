package com.fazli.vispar.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Enough of a title to draw its card and open its page without the network. */
@Serializable
data class SavedPoster(
    val id: Long,
    val type: ContentType,
    val title: String,
    val image: String,
    val cover: String,
    val year: Int,
    val imdb: Double,
    val genres: List<Genre>,
    val description: String? = null,
    val rating: Double? = null,
    val duration: String? = null,
    val country: List<Country>? = null,
    val sources: List<Source>? = null,
) {
    fun poster() = Poster(id, type, title, description.orEmpty(), year, imdb, rating ?: 0.0, duration, image, cover, genres, country.orEmpty(), sources.orEmpty())
}

@Serializable
data class EpisodeRef(val seasonIndex: Int, val episodeIndex: Int, val episodeId: Long, val title: String)

@Serializable
data class Progress(
    val key: String,
    val poster: SavedPoster,
    val episode: EpisodeRef? = null,
    val position: Double,
    val duration: Double,
    val updatedAt: Long,
) {
    /** Within the last 5% or two minutes. */
    val finished: Boolean get() = duration > 0 && (position >= duration * 0.95 || duration - position < 120)

    /** Worth offering to go on: past the first half minute and not finished. */
    val resumable: Boolean get() = position > 30 && !finished
}

@Serializable
data class Favorite(val poster: SavedPoster, val addedAt: Long)

@Serializable
data class Library(val favorites: List<Favorite> = emptyList(), val progress: Map<String, Progress> = emptyMap())

private const val MAX_PROGRESS = 300

fun progressKey(type: ContentType, id: Long, episodeId: Long? = null): String =
    if (episodeId == null || episodeId == 0L) "${type.key}:$id" else "${type.key}:$id:$episodeId"

/** The files of a film are kept with it. A series has none of its own. */
fun Poster.saved() = SavedPoster(id, type, title, image, cover, year, imdb, genres, description, rating, duration, country, sources.takeIf { type == ContentType.MOVIE })

private fun SavedPoster.isSame(other: SavedPoster) = type == other.type && id == other.id

fun Library.isFavorite(type: ContentType, id: Long): Boolean = favorites.any { it.poster.type == type && it.poster.id == id }

/** Adds or removes. `on` is what the viewer saw when tapping, which holds even if the library was still being read. */
fun Library.withFavorite(poster: SavedPoster, on: Boolean, now: Long): Library {
    val others = favorites.filterNot { it.poster.isSame(poster) }
    return copy(favorites = if (on) listOf(Favorite(poster, now)) + others else others)
}

/** Over the limit, the entries that were touched longest ago go. */
private fun Map<String, Progress>.capped(): Map<String, Progress> =
    if (size <= MAX_PROGRESS) this else values.sortedBy { it.updatedAt }.take(size - MAX_PROGRESS).map { it.key }.toSet().let { old -> filterKeys { it !in old } }

fun Library.withProgress(poster: SavedPoster, episode: EpisodeRef?, position: Double, duration: Double, now: Long): Library {
    if (duration == 0.0 || !duration.isFinite()) return this
    val key = progressKey(poster.type, poster.id, episode?.episodeId)
    val entry = Progress(key, poster.copy(sources = poster.sources.takeIf { poster.type == ContentType.MOVIE }), episode, position, duration, now)
    return copy(progress = (progress + (key to entry)).capped())
}

/** One row for each title, the episode seen last for a series, newest first. */
fun Library.continueWatching(): List<Progress> {
    val latest = LinkedHashMap<Pair<ContentType, Long>, Progress>()
    for (p in progress.values) {
        val title = p.poster.type to p.poster.id
        val current = latest[title]
        if (current == null || p.updatedAt >= current.updatedAt) latest[title] = p
    }
    return latest.values.filter { !it.finished && it.position > 10 }.sortedByDescending { it.updatedAt }
}

fun Library.history(): List<Progress> = progress.values.sortedByDescending { it.updatedAt }

/** The episode a series was left at. */
fun Library.lastEpisode(seriesId: Long): LastEpisode? {
    var best: Progress? = null
    for (p in progress.values) {
        if (p.poster.type == ContentType.SERIE && p.poster.id == seriesId && p.episode != null && (best == null || p.updatedAt >= best.updatedAt)) best = p
    }
    val episode = best?.episode ?: return null
    return LastEpisode(episode.seasonIndex, episode.episodeIndex, best.finished, episode.episodeId)
}

/** For a page opened without the lists: a link, or a restart. */
fun Library.find(type: ContentType, id: Long): SavedPoster? =
    favorites.find { it.poster.type == type && it.poster.id == id }?.poster ?: progress.values.find { it.poster.type == type && it.poster.id == id }?.poster

// Reading what is stored. Field by field and entry by entry: one odd entry never costs the others.

private fun readPoster(e: JsonElement?): SavedPoster? {
    val o = e as? JsonObject ?: return null
    val id = o["id"].number().toLong()
    val type = ContentType.of(o["type"].text()) ?: return null
    if (id == 0L) return null
    val p = parsePosters(kotlinx.serialization.json.JsonArray(listOf(o)), type).firstOrNull() ?: return null
    return SavedPoster(
        id, type, p.title, p.image, p.cover, p.year, p.imdb, p.genres,
        description = p.description.takeIf { "description" in o },
        rating = p.rating.takeIf { "rating" in o },
        duration = p.duration,
        country = p.country.takeIf { "country" in o },
        sources = p.sources.takeIf { "sources" in o },
    )
}

private fun readEpisode(e: JsonElement?): EpisodeRef? = (e as? JsonObject)?.let {
    EpisodeRef(it["seasonIndex"].number().toInt(), it["episodeIndex"].number().toInt(), it["episodeId"].number().toLong(), it["title"].text())
}

fun readLibrary(json: JsonElement?): Library {
    val o = json as? JsonObject ?: return Library()
    val favorites = o["favorites"].items { f -> readPoster(f["poster"])?.let { Favorite(it, f["addedAt"].number().toLong()) } }
    val progress = LinkedHashMap<String, Progress>()
    (o["progress"] as? JsonObject)?.forEach { (key, value) ->
        val v = value as? JsonObject ?: return@forEach
        val poster = readPoster(v["poster"]) ?: return@forEach
        progress[key] = Progress(key, poster, readEpisode(v["episode"]), v["position"].number(), v["duration"].number(), v["updatedAt"].number().toLong())
    }
    return Library(favorites, progress)
}
