package com.fazli.vispar.data

import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.fetchNewest
import com.fazli.vispar.core.isDue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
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
    val error: CatalogueError? = null,
    /** The page to read next, or null after the last one. */
    val next: Int? = 0,
) {
    val home: List<Poster> by lazy { (newest + pages).distinctBy { it.id } }
}

class PagedList(private val type: ContentType, private val catalogue: Catalogue, private val scope: CoroutineScope) {
    private val state = MutableStateFlow(ListState())
    val value: StateFlow<ListState> = state.asStateFlow()
    private var lookedAt = 0L
    private var refreshing = false

    /** Reads the next page, or the same one again after a failure. */
    fun more() {
        val page = state.value.next ?: return
        if (state.value.loading) return
        state.update { it.copy(loading = true, error = null) }
        scope.launch {
            try {
                val items = withRetry { catalogue.page(type, page) }
                if (page == 0) lookedAt = System.currentTimeMillis()
                state.update { it.copy(pages = (it.pages + items).distinctBy(Poster::id), loading = false, next = if (items.isEmpty()) null else page + 1) }
            } catch (e: CatalogueError) {
                state.update { it.copy(loading = false, error = e) }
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
                lookedAt = now
                state.update { it.copy(newest = added) }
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
