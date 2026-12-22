package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.FilterOptions
import com.fazli.vispar.core.Filters
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.SortKey
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.applyFilters

val FiltersSaver = Saver<Filters, String>(
    save = { StoreJson.encodeToString(Filters.serializer(), it) },
    restore = { StoreJson.decodeFromString(Filters.serializer(), it) },
)

private fun <T> List<T>.toggled(v: T): List<T> = if (v in this) this - v else this + v

@Composable
private fun BarButton(icon: Icons, text: String, label: String, onClick: () -> Unit, strong: Boolean = false, active: Boolean = false) {
    Focusable(
        onClick,
        Modifier
            .height(36.dp)
            .background(if (active) colors.accent else colors.surface, CircleShape)
            .then(if (active) Modifier else Modifier.outline(colors.line, CircleShape)),
        padding = PaddingValues(horizontal = if (active) 14.dp else 15.dp),
        ringRadius = 18.dp,
        label = label,
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, 16, if (active) colors.onAccent else colors.text)
            Txt(text, size = 13f, weight = if (strong) 700 else 600, color = if (active) colors.onAccent else if (strong) colors.text else colors.text2, line = 1.4f)
        }
    }
}

/** One row: the filters, how the list is sorted, then the most common genres. */
@Composable
fun FilterBar(value: Filters, onChange: (Filters) -> Unit, onOpen: () -> Unit, options: FilterOptions, found: Int, searchingMore: Boolean) {
    val n = value.activeCount
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            BarButton(
                Icons.FILTER,
                if (n > 0) "فیلترها · ${format.num(n)}" else "فیلترها",
                if (n > 0) "فیلترها، ${format.num(n)} فعال" else "فیلترها",
                onOpen,
                strong = true,
                active = n > 0,
            )
            BarButton(Icons.SORT, value.sort.label, "مرتب‌سازی: ${value.sort.label}", onOpen)
            Box(Modifier.padding(horizontal = 2.dp).size(1.dp, 22.dp).background(colors.line))
            // The order changes with every page; the remote stays on its genre.
            for (g in options.genres.take(10)) key(g) { Chip(g, { onChange(value.copy(genres = value.genres.toggled(g))) }, selected = g in value.genres) }
        }
        if (n > 0) Txt("${format.num(found)} نتیجه${if (searchingMore) " · در حال جستجو در صفحه‌های بیشتر…" else ""}", Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
    }
}

@Composable
private fun Group(title: String, chips: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Txt(title, Modifier.semantics { heading() }, size = 14f, weight = 800)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

/** `items`: everything read so far, to say how many titles are left. */
@Composable
fun FilterSheet(value: Filters, onApply: (Filters) -> Unit, onClose: () -> Unit, options: FilterOptions, type: ContentType, items: List<Poster>) {
    var draft by rememberSaveable(stateSaver = FiltersSaver) { mutableStateOf(value) }
    val count = remember(items, draft) { applyFilters(items, draft).size }
    val first = remember { FocusRequester() }
    Sheet(
        "فیلتر و مرتب‌سازی",
        onClose,
        actions = {
            Button(
                {
                    onApply(draft)
                    onClose()
                },
                Modifier.weight(1f).focusRequester(first),
                text = "نمایش ${format.num(count)} نتیجه",
                large = true,
            )
            val n = draft.activeCount
            Button({ draft = Filters(sort = draft.sort) }, text = if (n > 0) "پاک کردن (${format.num(n)})" else "پاک کردن", look = ButtonLook.SURFACE, large = true)
            if (window.isTv) LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        },
    ) {
        Group("مرتب‌سازی") {
            for (k in SortKey.entries) Chip(k.label, { draft = draft.copy(sort = k) }, selected = draft.sort == k)
        }
        if (options.genres.isNotEmpty()) {
            Group("ژانر") {
                for (g in options.genres) key(g) { Chip(g, { draft = draft.copy(genres = draft.genres.toggled(g)) }, selected = g in draft.genres) }
            }
        }
        Group("حداقل امتیاز IMDb") {
            for (n in listOf(0, 6, 7, 8, 9)) Chip(if (n > 0) "${format.num(n)}+" else "همه", { draft = draft.copy(minImdb = n) }, selected = draft.minImdb == n)
        }
        if (options.decades.isNotEmpty()) {
            Group("دهه") {
                for (d in options.decades) key(d) { Chip("دهه‌ی ${format.num(d)}", { draft = draft.copy(decades = draft.decades.toggled(d)) }, selected = d in draft.decades) }
            }
        }
        if (options.countries.isNotEmpty()) {
            Group("کشور") {
                for (c in options.countries.take(24)) key(c) { Chip(c, { draft = draft.copy(countries = draft.countries.toggled(c)) }, selected = c in draft.countries) }
            }
        }
        if (type == ContentType.MOVIE) {
            Group("کیفیت موجود") {
                for ((quality, label) in listOf(null to "همه", "2160" to "4K", "1080" to "1080p+", "720" to "720p+")) {
                    Chip(label, { draft = draft.copy(quality = quality) }, selected = draft.quality == quality)
                }
            }
        }
        Txt("فیلترها روی مواردی اعمال می‌شوند که تا الان بارگذاری شده‌اند؛ با پیمایش، صفحه‌های بیشتری جستجو می‌شود.", Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
    }
}
