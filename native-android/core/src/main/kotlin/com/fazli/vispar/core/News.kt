package com.fazli.vispar.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement

/** What is already known, so that only new titles and new episodes are announced. */
@Serializable
data class SeenTitles(
    val movie: List<Long> = emptyList(),
    val serie: List<Long> = emptyList(),
    val lastCheck: Long = 0,
    /** The first look only records what exists. */
    val seeded: Boolean = false,
    /** How many episodes each series had. */
    val episodes: Map<String, Int> = emptyMap(),
    val lastEpisodeCheck: Long = 0,
    /** When each series was last looked up. */
    val episodeChecks: Map<String, Long> = emptyMap(),
)

/** The messages that were closed, and those a notification was sent for. */
@Serializable
data class SeenNotices(val closed: List<String> = emptyList(), val notified: List<String> = emptyList())

fun readSeenTitles(json: JsonElement): SeenTitles = runCatching { StoreJson.decodeFromJsonElement<SeenTitles>(json) }.getOrDefault(SeenTitles())
fun readSeenNotices(json: JsonElement): SeenNotices = runCatching { StoreJson.decodeFromJsonElement<SeenNotices>(json) }.getOrDefault(SeenNotices())

/** The newest first, each once, and not more than `max`. */
fun <T> remember(known: List<T>, more: List<T>, max: Int): List<T> = (more + known).distinct().take(max)

@Serializable
data class NewEpisodes(val id: Long, val added: Int, val total: Int)

/** A series that is seen for the first time is only recorded, never announced. */
fun diffEpisodes(before: Map<String, Int>, now: Map<Long, Int>): Pair<List<NewEpisodes>, Map<String, Int>> {
    val next = LinkedHashMap(before)
    val fresh = mutableListOf<NewEpisodes>()
    for ((id, total) in now.toSortedMap()) {
        val had = before["$id"]
        if (had != null && total > had) fresh += NewEpisodes(id, total - had, total)
        // Never backwards: a list that is shorter for a while must not be announced again.
        next["$id"] = maxOf(had ?: 0, total)
    }
    return fresh to next
}

private const val RECENT = 4
private const val TURNS = 4

/** The series to look up now: those watched or saved last, then those that have waited longest. `activity`: when, by number. */
fun pickSeries(activity: Map<Long, Long>, checked: Map<String, Long>): List<Long> {
    val ids = activity.keys.sortedByDescending { activity.getValue(it) }
    return ids.take(RECENT) + ids.drop(RECENT).sortedBy { checked["$it"] ?: 0 }.take(TURNS)
}
