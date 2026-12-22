package com.fazli.vispar.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/** So long may further searches hold back the answer that is already there. */
const val FALLBACK_TIMEOUT_MS = 3_000L

/** Whether the answer for what is typed now is still to come: typing has not settled, or the request is out. */
fun searchWaiting(typed: String, searched: String, pending: Boolean): Boolean {
    val text = typed.jsTrim()
    return text.length >= MIN_SEARCH && (text != searched || pending)
}

/**
 * Asks for the cleaned text, then up to two other spellings when the server's plain comparison misses or finds
 * little, adds what the app already knows, and puts titles that match first. Only a failure of the first counts.
 */
suspend fun searchCatalog(raw: String, known: () -> List<Poster>, fetch: suspend (text: String, extra: Boolean) -> List<Poster>): List<Poster> {
    val primary = cleanQuery(raw)
    if (primary.length < MIN_SEARCH) return emptyList()
    val first = fetch(primary, false)
    val more = coroutineScope {
        fallbackPlans(primary, first).map { plan ->
            async {
                val found = try {
                    withTimeoutOrNull(FALLBACK_TIMEOUT_MS) { fetch(plan.query, true) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                found.orEmpty().filter { !plan.filterTitle || startsAtWordBoundary(it.title, primary) }
            }
        }.awaitAll().flatten()
    }
    return rankResults(first + more + matchCached(known(), raw), raw)
}

/** One search: the same words in capitals or with Arabic letters are the same one. */
class SearchText(val raw: String) {
    private val key = cleanQuery(raw).lower().ifEmpty { raw.lower() }
    override fun equals(other: Any?) = other is SearchText && other.key == key
    override fun hashCode() = key.hashCode()
}
