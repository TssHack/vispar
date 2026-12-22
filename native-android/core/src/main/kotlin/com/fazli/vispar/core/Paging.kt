package com.fazli.vispar.core

import kotlinx.serialization.Serializable

private const val MIN_RESULTS = 24
private const val MAX_AUTO_PAGES = 15

/** How far a list has been read. The names are those of the Expo app, so that the answers can be compared. */
@Serializable
data class Paging(
    val hasNextPage: Boolean,
    val isFetchingNextPage: Boolean,
    /** Stays true while the page is tried again. */
    val isFetchNextPageError: Boolean,
)

/** The last attempt at another page failed, and it is not being tried again right now. */
fun pageFailed(q: Paging): Boolean = q.isFetchNextPageError && !q.isFetchingNextPage

/** Whether reaching the end of the list reads more. After a failure only the retry button does. */
fun loadsMore(q: Paging): Boolean = q.hasNextPage && !q.isFetchingNextPage && !q.isFetchNextPageError

/**
 * Whether a filtered list reads another page by itself: too few matches so far, and more to read. A failed
 * page ends it, or the same request would repeat for as long as the connection is down.
 */
fun searchesOn(q: Paging, filtering: Boolean, found: Int, pages: Int): Boolean =
    filtering && found < MIN_RESULTS && q.hasNextPage && pages < MAX_AUTO_PAGES && !pageFailed(q)
