package com.fazli.vispar.data

import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Paging
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.fetchNewest
import com.fazli.vispar.core.isDue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One of the two lists of the catalogue, read page by page. `newest` are titles that came later and stand
 * in front on the home page only: the grid scrolls through `pages`, which must not move.
 */
data class ListState(
    val pages: List<Poster> = emptyList(),
    val newest: List<Poster> = emptyList(),
    val loading: Boolean = false,
    /** Stays while the page that failed is tried again. */
    val error: CatalogueError? = null,
    /** The page to read next, or null after the last one. */
    val next: Int? = 0,
    /** How many pages were read. */
    val read: Int = 0,
    /** What was read is being read once more from the first page on. */
    val reloading: Boolean = false,
) {
    val paging: Paging get() = pages.isNotEmpty().let { Paging(it && next != null, it && loading, it && error != null) }
    val home: List<Poster> by lazy { (newest + pages).distinctBy { it.id } }
}

class PagedList(private val type: ContentType, private val catalogue: Catalogue, private val scope: CoroutineScope) {
    private val state = MutableStateFlow(ListState())
    val value: StateFlow<ListState> = state.asStateFlow()
    private var lookedAt = 0L
    private var refreshing = false

    /** Reads a page or the whole list; one of the two at a time. */
    private var reading: Job? = null

    /** Reads the next page, or the same one again after a failure. */
    fun more() {
        val page = state.value.next ?: return
        if (state.value.loading) return
        reading?.cancel()
        state.update { it.copy(loading = true, reloading = false, error = it.error.takeIf { _ -> page > 0 }) }
        reading = scope.launch {
            try {
                val items = withRetry { catalogue.page(type, page) }
                if (page == 0) lookedAt = System.currentTimeMillis()
                state.update {
                    it.copy(pages = (it.pages + items).distinctBy(Poster::id), loading = false, error = null, next = if (items.isEmpty()) null else page + 1, read = page + 1)
                }
            } catch (e: CatalogueError) {
                // It may have failed just as another read took its place.
                ensureActive()
                state.update { it.copy(loading = false, error = e) }
            }
        }
    }

    /** For a viewer who pulls the list down: as many pages as before, from the first one on. The old ones stay until all are in. */
    fun reload() {
        reading?.cancel()
        state.update { it.copy(loading = it.pages.isEmpty(), reloading = true, error = null) }
        reading = scope.launch {
            try {
                val count = maxOf(1, state.value.read)
                val pages = mutableListOf<Poster>()
                var next: Int? = 0
                var read = 0
                while (next != null && read < count) {
                    val page = next
                    val items = withRetry { catalogue.page(type, page) }
                    if (page == 0) lookedAt = System.currentTimeMillis()
                    pages += items
                    read++
                    next = if (items.isEmpty()) null else page + 1
                }
                state.update { ListState(pages = pages.distinctBy(Poster::id), next = next, read = read) }
            } catch (e: CatalogueError) {
                ensureActive()
                // A list that is there stays, and says nothing about it.
                state.update { it.copy(loading = false, reloading = false, error = e.takeIf { _ -> it.pages.isEmpty() }) }
            }
        }
    }

    /** The first page, unless it is there or on its way. */
    fun start() {
        if (state.value.pages.isEmpty()) more()
    }

    /** The connection works again: a page that failed is read once more, and the newest titles are looked up. */
    fun online() {
        if (state.value.error != null) more()
        refresh()
    }

    /** For a viewer who comes back after a while: puts what was added since in front. */
    fun refresh() {
        val now = System.currentTimeMillis()
        if (refreshing || !isDue(lookedAt, now)) return
        refreshing = true
        scope.launch {
            try {
                val added = fetchNewest(state.value.home) { catalogue.page(type, it) }
                // A list that was read again in the meantime is the newer of the two.
                if (lookedAt <= now) {
                    lookedAt = now
                    state.update { it.copy(newest = added) }
                }
            } catch (_: CatalogueError) {
                // The list stays as it is; the next return tries again.
            } finally {
                refreshing = false
            }
        }
    }

    private suspend fun <T> withRetry(run: suspend () -> T): T = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (_: CatalogueError) {
        delay(1000)
        run()
    }
}
