package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.SavedPoster
import com.fazli.vispar.core.continueWatching
import com.fazli.vispar.core.isFavorite
import com.fazli.vispar.core.optionsFrom
import com.fazli.vispar.core.progressKey
import com.fazli.vispar.core.saved
import com.fazli.vispar.core.withFavorite

/** Where the home page can lead to. */
class HomeActions(
    val open: (Poster) -> Unit,
    val play: (Poster) -> Unit,
    val resume: (SavedPoster) -> Unit,
    val select: (Tab) -> Unit,
    val genre: (String) -> Unit,
    val claim: FocusClaim,
)

@Composable
fun HomeScreen(app: VisparApp, actions: HomeActions) {
    val settings by app.settings.value.collectAsStateWithLifecycle()
    val library by app.library.value.collectAsStateWithLifecycle()
    val movieList by app.movies.value.collectAsStateWithLifecycle()
    val seriesList by app.series.value.collectAsStateWithLifecycle()
    val movies = movieList.home
    val series = seriesList.home
    val both = remember(movies, series) { movies + series }
    val genres = remember(both) { optionsFrom(both).genres }
    val featured = remember(movies, series) {
        (movies.filter { it.cover.isNotEmpty() }.take(4) + series.filter { it.cover.isNotEmpty() }.take(2)).take(6)
    }
    val topRated = remember(both) { both.filter { it.imdb > 0 }.sortedByDescending { it.imdb }.take(20) }
    val genreRows = remember(both, genres) {
        genres.take(3).map { g -> g to both.filter { p -> p.genres.any { it.title == g } }.take(20) }.filter { it.second.size >= 4 }
    }
    val watching = remember(library) { library.continueWatching().take(15) }
    val mine = remember(library.favorites) { library.favorites.map { it.poster.poster() } }
    val phone = !window.isTv && !window.isWide
    val show = settings.home

    fun card(withType: Boolean): @Composable (Poster, (Boolean) -> Unit) -> Unit = { poster, onFocus ->
        // Cards of series have no progress line; their episodes do.
        val progress = if (poster.type == ContentType.MOVIE) library.progress[progressKey(poster.type, poster.id)] else null
        val share = if (progress != null && progress.duration > 0) (progress.position / progress.duration).toFloat() else 0f
        PosterCard(poster, window.posterWidth, TitleMarks(library.isFavorite(poster.type, poster.id), share), settings.showRatings, { actions.open(poster) }, withType, onFocus)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.bg)
            .verticalScroll(rememberScrollState())
            .padding(top = if (phone) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() else 0.dp, bottom = 40.dp),
    ) {
        if (phone) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = window.gutter.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { Logo(30) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(Icons.SETTINGS, "تنظیمات") { actions.select(Tab.SETTINGS) }
                    IconButton(Icons.SEARCH, "جستجو") { actions.select(Tab.SEARCH) }
                }
            }
        }
        Hero(
            featured,
            loading = movieList.loading && movies.isEmpty(),
            auto = settings.heroAuto,
            claim = actions.claim,
            isFavorite = { library.isFavorite(it.type, it.id) },
            onPlay = actions.play,
            onOpen = actions.open,
            onFavorite = { p ->
                val on = !library.isFavorite(p.type, p.id)
                app.library.update { it.withFavorite(p.saved(), on, System.currentTimeMillis()) }
            },
        )
        if (genres.isNotEmpty() && !window.isTv) {
            LazyRow(Modifier.padding(top = 18.dp), contentPadding = PaddingValues(horizontal = window.gutter.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(genres.take(12)) { Chip(it, { actions.genre(it) }) }
            }
        }
        if (show.continueWatching) {
            ContinueRail(watching, { actions.resume(it.poster) }, { p -> app.library.update { it.copy(progress = it.progress - p.key) } }, { actions.select(Tab.LIBRARY) })
        }
        if (show.myList && mine.isNotEmpty()) Rail("لیست من", mine, card(true), onSeeAll = { actions.select(Tab.LIBRARY) })
        if (show.movies) {
            Rail(
                "تازه‌ترین فیلم‌ها", movies, card(false),
                loading = movieList.loading, error = movieList.error, onRetry = app.movies::more,
                onSeeAll = { actions.select(Tab.MOVIES) }, onEnd = app.movies::more, steady = true,
            )
        }
        if (show.series) {
            Rail(
                "سریال‌های جدید", series, card(false),
                loading = seriesList.loading, error = seriesList.error, onRetry = app.series::more,
                onSeeAll = { actions.select(Tab.SERIES) }, onEnd = app.series::more, steady = true,
            )
        }
        if (show.topRated && topRated.size >= 4) Rail("برترین‌ها از نظر IMDb", topRated, card(true), subtitle = "از میان فیلم‌ها و سریال‌های تازه", steady = true)
        if (show.genres) genreRows.forEach { (genre, items) -> key(genre) { Rail(genre, items, card(true), steady = true) } }
    }
}
