package com.fazli.vispar.core

import kotlinx.serialization.Serializable

@Serializable
data class LastEpisode(val seasonIndex: Int, val episodeIndex: Int, val finished: Boolean, val episodeId: Long? = null)

@Serializable
data class NextUp(val s: Int, val e: Int, val resume: Boolean)

/** A season that exists: the catalogue may have dropped the one that was open or saved. */
fun clampSeason(index: Int, count: Int): Int = maxOf(0, minOf(index, count - 1))

/**
 * Where a saved episode is now. Positions count playable episodes, so they shift when the catalogue adds
 * a file to an earlier one: the id finds it first, and the saved position is for entries without one.
 */
fun locateEpisode(seasons: List<Season>, seasonIndex: Int, episodeIndex: Int, episodeId: Long?): Pair<Int, Int> {
    if (episodeId != null && episodeId != 0L) {
        seasons.forEachIndexed { s, season ->
            val e = season.episodes.indexOfFirst { it.id == episodeId }
            if (e >= 0) return s to e
        }
    }
    return seasonIndex to episodeIndex
}

/** What the main button plays: the episode that was left, the one after it when it was finished, or the first. */
fun nextUp(seasons: List<Season>, last: LastEpisode?): NextUp? {
    fun has(s: Int, e: Int) = seasons.getOrNull(s)?.episodes?.getOrNull(e) != null
    if (last != null) {
        val (s, e) = locateEpisode(seasons, last.seasonIndex, last.episodeIndex, last.episodeId)
        when {
            !last.finished -> if (has(s, e)) return NextUp(s, e, true)
            has(s, e + 1) -> return NextUp(s, e + 1, false)
            has(s + 1, 0) -> return NextUp(s + 1, 0, false)
        }
    }
    return if (has(0, 0)) NextUp(0, 0, false) else null
}
