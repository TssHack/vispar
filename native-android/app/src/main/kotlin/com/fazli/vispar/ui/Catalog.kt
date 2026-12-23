package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Filters
import com.fazli.vispar.core.Library
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.applyFilters
import com.fazli.vispar.core.gridMetrics
import com.fazli.vispar.core.loadsMore
import com.fazli.vispar.core.optionsFrom
import com.fazli.vispar.core.searchesOn
import com.fazli.vispar.data.CatalogueError
import kotlinx.coroutines.flow.distinctUntilChanged

/** Cards keep their own width; what is left of the row stays empty at its end. */
class Cells(private val columns: Int, private val cell: Int) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> = List(columns) { cell.dp.roundToPx() }
}

/** What the end of a list looks like and does. */
class ListEnd(
    /** Changes whenever more was read. */
    val page: Any?,
    val onReached: () -> Unit,
    val loading: Boolean,
    /** The next page could not be read. Stays true while it is tried again. */
    val failed: Boolean,
)

/** Posters in columns, read further as the viewer scrolls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CatalogGrid(
    title: String,
    items: List<Poster>,
    library: Library,
    showRatings: Boolean,
    claim: FocusClaim,
    grid: LazyGridState,
    loading: Boolean,
    error: CatalogueError?,
    onRetry: () -> Unit,
    onOpen: (Poster) -> Unit,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    end: ListEnd? = null,
    showType: Boolean = false,
    empty: @Composable () -> Unit = { EmptyState("چیزی پیدا نشد") },
    header: @Composable () -> Unit,
) {
    val m = gridMetrics(window)
    val phone = !window.isTv && !window.isWide
    val tv = window.isTv

    val reached by rememberUpdatedState(end)
    LaunchedEffect(grid) {
        snapshotFlow {
            val info = grid.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()
            val near = last != null && run {
                val row = last.size.height + info.mainAxisItemSpacing
                val rows = (info.totalItemsCount - 1 - last.index + info.maxSpan - 1) / info.maxSpan
                // Less than half a screen is left below.
                last.offset.y + last.size.height - info.viewportEndOffset + rows * row <= info.viewportSize.height / 2
            }
            // Asked again after every page: a filter may leave too few titles to scroll.
            Triple(near, info.totalItemsCount, reached?.page)
        }.distinctUntilChanged().collect { (near) -> if (near) reached?.onReached?.invoke() }
    }

    // The page reaches below the keyboard: without this room its last rows could not be brought above it.
    val keyboard = WindowInsets.ime.exclude(WindowInsets.navigationBars).asPaddingValues().calculateBottomPadding()
    val page = @Composable {
        LazyVerticalGrid(
            columns = remember(m) { Cells(m.columns, m.cell) },
            modifier = Modifier.fillMaxSize(),
            state = grid,
            contentPadding = PaddingValues(
                start = window.gutter.dp,
                end = window.gutter.dp,
                top = 14.dp + if (phone) statusBar else 0.dp,
                bottom = 32.dp + keyboard,
            ),
            verticalArrangement = Arrangement.spacedBy((m.gap + 8).dp),
            horizontalArrangement = Arrangement.spacedBy(m.gap.dp),
        ) {
            val whole: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
            item(key = "header", span = whole, contentType = "header") {
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Txt(title, Modifier.fillMaxWidth().semantics { heading() }, size = if (tv) 30f else 26f, weight = 800)
                    header()
                }
            }
            if (items.isEmpty()) {
                item(key = "empty", span = whole, contentType = "empty") {
                    when {
                        loading -> Column(verticalArrangement = Arrangement.spacedBy(m.gap.dp)) {
                            repeat(3) {
                                Row(horizontalArrangement = Arrangement.spacedBy(m.gap.dp)) { repeat(m.columns) { Skeleton(Modifier.size(m.cell.dp, (m.cell * 1.5f).dp), 14.dp) } }
                            }
                        }
                        else -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { if (error != null) ErrorState(errorText(error), onRetry) else empty() }
                    }
                }
            }
            itemsIndexed(items, key = { _, p -> p.key }, contentType = { _, _ -> "poster" }) { i, poster ->
                PosterCard(poster, m.cell, library.marks(poster), showRatings, { onOpen(poster) }, Modifier.claims(claim, i), showType)
            }
            if (end != null) {
                val failure = error.takeIf { end.failed && items.isNotEmpty() }
                if (failure != null) {
                    item(key = "failed", span = whole, contentType = "failed") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            // While it is tried again the button stays, so that a remote keeps its place; then the first new title takes over.
                            ErrorState(
                                errorText(failure),
                                {
                                    claim.handTo(items.size)
                                    onRetry()
                                },
                                compact = true,
                                retrying = end.loading,
                            )
                        }
                    }
                } else if (end.loading) {
                    item(key = "more", span = whole, contentType = "more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) { Wheel(colors.accent) }
                    }
                }
            }
        }
    }

    if (onRefresh == null || tv) {
        Box(Modifier.fillMaxSize().background(colors.bg)) { page() }
    } else {
        val pull = rememberPullToRefreshState()
        PullToRefreshBox(
            refreshing,
            onRefresh,
            Modifier.fillMaxSize().background(colors.bg),
            pull,
            indicator = { PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter), containerColor = Color(0xFFFAFAFA), color = Color.Black) },
        ) { page() }
    }
}

/** The films or the series, with filters. `asked`: a genre chosen on another page, taken over once. */
@Composable
fun CatalogScreen(app: VisparApp, type: ContentType, title: String, claim: FocusClaim, asked: String?, onAsked: () -> Unit, onOpen: (Poster) -> Unit) {
    val list = if (type == ContentType.MOVIE) app.movies else app.series
    val state by list.value.collectAsStateWithLifecycle()
    val library by app.library.value.collectAsStateWithLifecycle()
    val settings by app.settings.value.collectAsStateWithLifecycle()
    var filters by rememberSaveable(stateSaver = FiltersSaver) { mutableStateOf(Filters()) }
    var open by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(asked) {
        if (asked != null) {
            filters = Filters(genres = listOf(asked))
            onAsked()
        }
    }
    val items = remember(state.pages, filters) { applyFilters(state.pages, filters) }
    val options = remember(state.pages) { optionsFrom(state.pages) }
    val filtering = filters.activeCount > 0
    val paging = state.paging
    // The server has no filters: with few matches so far, further pages are read here.
    val searching = searchesOn(paging, filtering, items.size, state.read)
    LaunchedEffect(searching, state.loading, state.read) {
        if (searching && !state.loading) list.more()
    }
    val searchingMore = searching || filtering && paging.isFetchingNextPage

    val grid = rememberLazyGridState()
    // The list stays where it is when its order changes: by a filter, or by a page of a sorted list. A lazy grid
    // would follow the title at the top instead, and in a sorted list stay near the end and read page after page.
    val before = remember { arrayOf(items) }
    SideEffect {
        val old = before[0]
        if (old !== items) {
            val appended = items.size >= old.size && old.indices.all { old[it].key == items[it].key }
            if (!appended) grid.requestScrollToItem(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset)
            before[0] = items
        }
    }

    CatalogGrid(
        title,
        items,
        library,
        settings.showRatings,
        claim,
        grid,
        loading = state.loading && state.pages.isEmpty() || filtering && items.isEmpty() && searchingMore,
        error = state.error,
        onRetry = {
            // The button goes away with the empty page.
            if (items.isEmpty()) claim.handTo(START)
            list.more()
        },
        onOpen = onOpen,
        refreshing = state.reloading,
        onRefresh = list::reload,
        end = ListEnd(state.next, { if (loadsMore(list.value.value.paging)) list.more() }, paging.isFetchingNextPage, paging.isFetchNextPageError),
        empty = {
            if (filtering) {
                EmptyState("موردی با این فیلترها پیدا نشد", "فیلترها را کمتر کنید یا پاکشان کنید.") {
                    Button(
                        {
                            claim.handTo(START)
                            filters = Filters(sort = filters.sort)
                        },
                        text = "پاک کردن فیلترها",
                        look = ButtonLook.SURFACE,
                    )
                }
            } else {
                EmptyState("چیزی پیدا نشد")
            }
        },
    ) {
        FilterBar(filters, { filters = it }, { open = true }, options, items.size, searchingMore)
    }
    if (open) FilterSheet(filters, { filters = it }, { open = false }, options, type, state.pages)
}
