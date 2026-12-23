package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.VisparApp
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.MIN_SEARCH
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.SearchText
import com.fazli.vispar.core.jsTrim
import com.fazli.vispar.core.removeRecent
import com.fazli.vispar.core.searchWaiting
import com.fazli.vispar.data.Load
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

private const val FIELD = "field"
private val NotAsked = MutableStateFlow<Load<List<Poster>>>(Load.Loading)

/** `asked`: words written somewhere else, taken over once. */
@Composable
fun SearchScreen(app: VisparApp, claim: FocusClaim, asked: String?, onAsked: () -> Unit, onOpen: (Poster) -> Unit) {
    val library by app.library.value.collectAsStateWithLifecycle()
    val settings by app.settings.value.collectAsStateWithLifecycle()
    val recent by app.recent.value.collectAsStateWithLifecycle()
    val field = rememberTextFieldState()
    // The keyboard comes up by itself only the first time, and neither on a TV nor for words that are written already.
    val tv = window.isTv
    var met by rememberSaveable { mutableStateOf(tv || !asked.isNullOrEmpty()) }
    LaunchedEffect(asked) {
        if (asked == null) return@LaunchedEffect
        field.setTextAndPlaceCursorAtEnd(asked)
        onAsked()
    }
    val query = field.text.toString()
    // Null: both kinds.
    var only by rememberSaveable { mutableStateOf<ContentType?>(null) }
    val typed = query.jsTrim()
    var searched by remember { mutableStateOf(typed) }
    LaunchedEffect(typed) {
        delay(350)
        searched = typed
    }
    val asked = searched.length >= MIN_SEARCH
    // By key, or the answer to other words would be there for a moment.
    val answer by key(searched) { remember { if (asked) app.searches.of(SearchText(searched)) else NotAsked }.collectAsStateWithLifecycle() }
    // A slow answer to words that are no longer there would only hold up the next one.
    // Held apart: once this runs, `searched` is already the next one.
    val words = SearchText(searched)
    DisposableEffect(words) { onDispose { app.searches.drop(words) } }
    val found = (answer as? Load.Done)?.value
    LaunchedEffect(query, found) { app.rememberSoon(query.takeIf { typed.length >= MIN_SEARCH && !found.isNullOrEmpty() }) }
    val all = found.orEmpty()
    val items = remember(all, only) { all.filter { only == null || it.type == only } }
    val ready = typed.length >= MIN_SEARCH

    val tap = remember { KeyboardTap() }
    Box(Modifier.closesKeyboard(tap)) {
        CatalogGrid(
            "جستجو",
            if (ready) items else emptyList(),
            library,
            settings.showRatings,
            claim,
            rememberLazyGridState(),
            loading = searchWaiting(query, searched, answer is Load.Loading),
            error = (answer as? Load.Failed)?.error,
            onRetry = {
                claim.handTo(START)
                app.searches.load(SearchText(searched))
            },
            onOpen = onOpen,
            onRefresh = { if (asked) app.searches.load(SearchText(searched)) },
            showType = true,
            empty = { EmptyState(if (ready) "نتیجه‌ای برای «$typed» پیدا نشد" else "دست‌کم دو حرف بنویسید") },
        ) {
            SearchField(field, claim, tap, !met, { met = true }) { app.rememberSearch(query) }
            if (!ready && recent.isNotEmpty()) {
                RecentSearches(
                    recent,
                    claim,
                    onChoose = {
                        // This list goes away, and the remote with it.
                        claim.handTo(START)
                        field.setTextAndPlaceCursorAtEnd(it)
                    },
                    onForget = { q ->
                        val i = recent.indexOf(q)
                        claim.handTo((recent.getOrNull(i + 1) ?: recent.getOrNull(i - 1))?.let { "forget/$it" } ?: FIELD)
                        app.recent.update { removeRecent(it, q) }
                    },
                    onClear = {
                        claim.handTo(FIELD)
                        app.recent.update { emptyList() }
                    },
                )
            }
            if (ready && all.isNotEmpty()) {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("همه · ${format.num(all.size)}", { only = null }, only == null, Role.Tab)
                    Chip("فیلم · ${format.num(all.count { it.type == ContentType.MOVIE })}", { only = ContentType.MOVIE }, only == ContentType.MOVIE, Role.Tab)
                    Chip("سریال · ${format.num(all.count { it.type == ContentType.SERIE })}", { only = ContentType.SERIE }, only == ContentType.SERIE, Role.Tab)
                }
            }
        }
    }
}

/** Whether the finger that is down now came down on the text field. */
private class KeyboardTap {
    var onField = false
    val field = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onField = true
        }
    }
}

/** As in the Expo app: while the keyboard is open, a tap beside the field closes it and does nothing else. */
@Composable
private fun Modifier.closesKeyboard(tap: KeyboardTap): Modifier {
    val focus = LocalFocusManager.current
    val density = LocalDensity.current
    val keyboard by rememberUpdatedState(WindowInsets.ime.getBottom(density) > 0)
    return pointerInput(Unit) {
        awaitEachGesture {
            tap.onField = false
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!keyboard) return@awaitEachGesture
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == down.id } ?: return@awaitEachGesture
                // The list was moved.
                if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@awaitEachGesture
                if (change.changedToUpIgnoreConsumed()) {
                    if (!tap.onField) {
                        change.consume()
                        focus.clearFocus()
                    }
                    return@awaitEachGesture
                }
            }
        }
    }
}

@Composable
private fun SearchField(field: TextFieldState, claim: FocusClaim, tap: KeyboardTap, first: Boolean, onFirst: () -> Unit, onDone: () -> Unit) {
    val written = field.text.isNotEmpty()
    val tv = window.isTv
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val ask = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (first) runCatching { ask.requestFocus() }
        onFirst()
    }
    // The remote passes over the field without a keyboard. The centre button opens it, as in any other field of a TV.
    val keyboard = LocalSoftwareKeyboardController.current
    var typing by remember { mutableStateOf(false) }
    LaunchedEffect(typing) {
        if (!typing) return@LaunchedEffect
        // The field listens to the keyboard only once it has been told to.
        withFrameNanos {}
        keyboard?.show()
    }
    val centre = Modifier.onPreviewKeyEvent {
        // Some remotes send "enter" for it.
        val enter = it.key == Key.Enter || it.key == Key.NumPadEnter
        if (!tv || it.key != Key.DirectionCenter && !(enter && !typing)) return@onPreviewKeyEvent false
        // With the button up again, or letting go would already press a letter.
        if (it.type == KeyEventType.KeyUp) {
            if (typing) keyboard?.show() else typing = true
        }
        true
    }
    val shape = RoundedCornerShape(16.dp)
    Row(
        // The field draws no outline of its own, so focus shows on this border.
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(colors.surface, shape)
            .border(1.5.dp, if (focused || written) colors.accent else colors.line, shape)
            .padding(horizontal = 15.5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.SEARCH, 20, colors.muted)
        BasicTextField(
            field,
            Modifier.weight(1f).then(tap.field).claims(claim, FIELD).then(centre).focusRequester(ask).onFocusChanged {
                focused = it.isFocused
                if (!focused) typing = false
            }.semantics { contentDescription = "عبارت جستجو" },
            textStyle = letters(15f),
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Search, showKeyboardOnFocus = !tv || typing),
            onKeyboardAction = {
                onDone()
                // Without focus the remote would go anywhere on the page.
                if (tv) {
                    typing = false
                    keyboard?.hide()
                } else focus.clearFocus()
            },
            decorator = { letters ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (!written) Txt("نام فیلم یا سریال…", Modifier.fillMaxWidth(), size = 15f, color = colors.muted, maxLines = 1)
                    letters()
                }
            },
        )
        if (written) {
            Focusable({
                claim.handTo(FIELD)
                field.clearText()
            }, Modifier.size(32.dp).background(colors.surface2, CircleShape), ringRadius = 14.dp, label = "پاک کردن", contentAlignment = Alignment.Center) { Icon(Icons.CLOSE, 14) }
        }
    }
}

@Composable
private fun RecentSearches(recent: List<String>, claim: FocusClaim, onChoose: (String) -> Unit, onForget: (String) -> Unit, onClear: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Txt("جستجوهای اخیر", size = 13f, weight = 700, color = colors.text2)
            Focusable(onClear, ringRadius = 8.dp, label = "پاک کردن همه جستجوهای اخیر", padding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) { Txt("پاک کردن همه", size = 12f, weight = 600, color = colors.muted) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (q in recent) {
                key(q) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Chip(q, { onChoose(q) })
                        Focusable({ onForget(q) }, Modifier.claims(claim, "forget/$q").width(36.dp).height(44.dp), ringRadius = 14.dp, label = "حذف «$q» از جستجوهای اخیر", contentAlignment = Alignment.Center) { Icon(Icons.CLOSE, 12, colors.muted) }
                    }
                }
            }
        }
    }
}
