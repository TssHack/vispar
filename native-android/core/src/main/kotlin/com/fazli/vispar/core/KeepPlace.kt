package com.fazli.vispar.core

private val Poster.title2 get() = type to id

/**
 * What a row shows when the list behind it changes. While the viewer is inside the row nothing they see
 * may move: what is new waits at the end, and takes its own place once they leave.
 */
fun keepPlace(shown: List<Poster>, next: List<Poster>, inside: Boolean): List<Poster> {
    if (!inside || shown.isEmpty()) return next
    val here = shown.map { it.title2 }.toSet()
    return shown + next.filter { it.title2 !in here }
}

/** `items` are on screen; `latest` is the newest list, another one only while the slide on screen is not in it. */
data class Slides(val items: List<Poster>, val index: Int, val latest: List<Poster>)

/** The slider after its list changed: the slide on screen stays. */
fun keepSlide(shown: Slides, latest: List<Poster>): Slides {
    val current = shown.items.getOrNull(shown.index) ?: return Slides(latest, 0, latest)
    val at = latest.indexOfFirst { it.title2 == current.title2 }
    return if (at < 0) shown.copy(latest = latest) else Slides(latest, at, latest)
}

/** The slider after moving to slide `n` of those on screen. */
fun toSlide(shown: Slides, n: Int): Slides =
    Slides(shown.latest, maxOf(0, shown.latest.indexOfFirst { it.title2 == shown.items.getOrNull(n)?.title2 }), shown.latest)

private const val NEWEST_AFTER_MS = 60 * 60_000L
private const val NEWEST_PAGES = 3

/** Whether a list whose first page came at `at` (0: not yet) is due for another look. */
fun isDue(at: Long, now: Long): Boolean = at > 0 && now - at >= NEWEST_AFTER_MS

/** The newest titles, up to the page that reaches what is already known. */
suspend fun fetchNewest(known: List<Poster>, page: suspend (Int) -> List<Poster>): List<Poster> {
    val ids = known.map { it.id }.toSet()
    val out = mutableListOf<Poster>()
    for (n in 0 until NEWEST_PAGES) {
        val items = page(n)
        out += items
        if (items.isEmpty() || items.any { it.id in ids }) break
    }
    return out
}
