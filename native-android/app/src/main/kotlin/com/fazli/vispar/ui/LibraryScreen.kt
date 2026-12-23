package com.fazli.vispar.ui

import android.app.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.R
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.Progress
import com.fazli.vispar.core.continueWatching
import com.fazli.vispar.core.history
import com.fazli.vispar.core.joinMeta
import com.fazli.vispar.core.libraryMetrics

private enum class Shelf { LIST, CONTINUE, HISTORY }

/** Asks with the dialog of Android itself. */
@Composable
fun rememberConfirm(): (title: String, message: String, yes: String, onYes: () -> Unit) -> Unit {
    val context = LocalContext.current
    val style = if (colors.dark) R.style.Question else R.style.QuestionLight
    return { title, message, yes, onYes ->
        AlertDialog.Builder(context, style).setTitle(title).setMessage(message).setCancelable(false)
            .setNegativeButton("انصراف", null)
            .setPositiveButton(yes) { _, _ -> onYes() }
            .show()
    }
}

/** The viewer's list, what they are in the middle of, and all they have watched. */
@Composable
fun LibraryScreen(app: VisparApp, claim: FocusClaim, links: Links) {
    val library by app.library.value.collectAsStateWithLifecycle()
    val settings by app.settings.value.collectAsStateWithLifecycle()
    var shelf by rememberSaveable { mutableStateOf(Shelf.LIST) }
    val watching = remember(library.progress) { library.continueWatching() }
    val history = remember(library.progress) { library.history() }
    // Two cards with one key would end the app, and a restored copy may hold a title twice.
    val mine = remember(library.favorites) { library.favorites.distinctBy { it.poster.type to it.poster.id } }
    val m = libraryMetrics(window)
    val phone = !window.isTv && !window.isWide
    val top = 14.dp + if (phone) WindowInsets.statusBars.asPaddingValues().calculateTopPadding() else 0.dp
    val ask = rememberConfirm()

    fun place(of: Shelf) = "shelf/$of"
    // Coming back to a list that is empty by now, the remote finds no poster to start at. A first visit leaves it in the side bar.
    val start = if (library.favorites.isEmpty() && claim.returned) Modifier.claims(claim, START) else Modifier
    // The buttons are drawn anew with the list under them.
    val choose = { to: Shelf ->
        claim.handTo(place(to))
        shelf = to
    }
    val cells = when (shelf) {
        Shelf.LIST -> m.posters
        Shelf.CONTINUE -> m.cards
        Shelf.HISTORY -> m.history
    }
    // Each of them starts at its top, as in the Expo app.
    key(shelf) {
        LazyVerticalGrid(
            columns = remember(cells) { Cells(cells.columns, cells.cell) },
            modifier = Modifier.fillMaxSize().background(colors.bg),
            state = rememberLazyGridState(),
            contentPadding = PaddingValues(start = window.gutter.dp, end = window.gutter.dp, top = top, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy((if (shelf == Shelf.HISTORY) m.gap else m.gap + 8).dp),
            horizontalArrangement = Arrangement.spacedBy(m.gap.dp),
        ) {
            whole("header") {
                Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Txt("کتابخانه", Modifier.fillMaxWidth().semantics { heading() }, size = if (window.isTv) 30f else 26f, weight = 800)
                    FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Chip("لیست من · ${format.num(library.favorites.size)}", { choose(Shelf.LIST) }, shelf == Shelf.LIST, Role.Tab, start.claims(claim, place(Shelf.LIST)))
                        Chip("ادامه‌ی تماشا · ${format.num(watching.size)}", { choose(Shelf.CONTINUE) }, shelf == Shelf.CONTINUE, Role.Tab, Modifier.claims(claim, place(Shelf.CONTINUE)))
                        Chip("تاریخچه", { choose(Shelf.HISTORY) }, shelf == Shelf.HISTORY, Role.Tab, Modifier.claims(claim, place(Shelf.HISTORY)))
                        Spacer(Modifier.weight(1f))
                        if (shelf == Shelf.LIST && library.favorites.isNotEmpty()) {
                            Button({ ask("پاک کردن لیست من", "همه‌ی موارد لیست حذف می‌شوند.", "پاک کن") {
                                claim.handTo(place(Shelf.LIST))
                                app.library.update { it.copy(favorites = emptyList()) }
                            } }, text = "پاک کردن لیست", icon = Icons.TRASH, look = ButtonLook.GHOST)
                        }
                        if (shelf == Shelf.HISTORY && history.isNotEmpty()) {
                            Button({ ask("پاک کردن تاریخچه", "تاریخچه و ادامه‌ی تماشا پاک می‌شوند.", "پاک کن") {
                                claim.handTo(place(Shelf.HISTORY))
                                app.library.update { it.copy(progress = emptyMap()) }
                            } }, text = "پاک کردن تاریخچه", icon = Icons.TRASH, look = ButtonLook.GHOST)
                        }
                    }
                }
            }
            when (shelf) {
                Shelf.LIST -> {
                    if (library.favorites.isEmpty()) whole("empty") { Middle { EmptyState("لیست شما خالی است", "با دکمه‌ی نشانک روی هر فیلم یا سریال، آن را به این لیست اضافه کنید.") } }
                    itemsIndexed(mine, key = { _, f -> "${f.poster.type}-${f.poster.id}" }) { i, favorite ->
                        val poster = remember(favorite) { favorite.poster.poster() }
                        PosterCard(poster, cells.cell, library.marks(poster), settings.showRatings, { links.open(poster) }, Modifier.claims(claim, i), showType = true)
                    }
                }
                Shelf.CONTINUE -> {
                    if (watching.isEmpty()) whole("empty") { Middle { EmptyState("چیزی برای ادامه نیست", "هر چه را نیمه‌کاره ببینید، اینجا می‌آید.") } }
                    items(watching, key = { it.key }) { p ->
                        ContinueCard(p, cells.cell, { links.resume(p) }, if (window.isTv) null else ({ app.library.update { it.copy(progress = it.progress - p.key) } }), Modifier.claims(claim, "continue/${p.key}"))
                    }
                }
                Shelf.HISTORY -> {
                    if (history.isEmpty()) whole("empty") { Middle { EmptyState("تاریخچه خالی است") } }
                    itemsIndexed(history, key = { _, p -> p.key }) { i, p ->
                        HistoryRow(p, cells.cell, Modifier.claims(claim, "history/${p.key}"), { if (p.finished) links.open(p.poster.poster()) else links.resume(p) }) {
                            claim.handTo((history.getOrNull(i + 1) ?: history.getOrNull(i - 1))?.let { "history/${it.key}" } ?: place(Shelf.HISTORY))
                            app.library.update { it.copy(progress = it.progress - p.key) }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyGridScope.whole(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }, contentType = key) { content() }

@Composable
private fun Middle(content: @Composable () -> Unit) = Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { content() }

@Composable
private fun HistoryRow(p: Progress, width: Int, open: Modifier, onOpen: () -> Unit, onRemove: () -> Unit) {
    val share = if (p.duration > 0) (p.position / p.duration).toFloat().coerceIn(0f, 1f) else 0f
    Row(
        Modifier.width(width.dp).background(colors.surface, RoundedCornerShape(14.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Focusable(onOpen, open.weight(1f), ringRadius = 12.dp, label = p.poster.title) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Art(p.poster.cover.ifEmpty { p.poster.image }, p.poster.id, Modifier.size(112.dp, 64.dp), radius = 10.dp) {
                    ProgressLine(share, Color.White.copy(alpha = 0.25f), Modifier.align(Alignment.BottomCenter), 3.dp)
                }
                Column(Modifier.weight(1f)) {
                    Txt(p.poster.title, Modifier.fillMaxWidth(), weight = 700, maxLines = 1)
                    Txt(
                        joinMeta(
                            p.episode?.let { "فصل ${format.num(it.seasonIndex + 1)} · قسمت ${format.num(it.episodeIndex + 1)}" },
                            if (p.finished) "تماشا شد" else "${format.clock(p.position)} از ${format.clock(p.duration)}",
                            format.ago(System.currentTimeMillis() - p.updatedAt),
                        ),
                        Modifier.fillMaxWidth(),
                        size = 12f,
                        color = colors.muted,
                        maxLines = 1,
                    )
                }
            }
        }
        Focusable(onRemove, Modifier.size(40.dp), ringRadius = 12.dp, label = "حذف ${p.poster.title} از تاریخچه", contentAlignment = Alignment.Center) { Icon(Icons.CLOSE, 16, colors.muted) }
    }
}
