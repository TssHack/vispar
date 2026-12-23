package com.fazli.vispar.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The place of a page where the remote starts. */
const val START = 0

/**
 * Where the remote goes on a page of a TV: first to its start, and when the viewer comes back from a page
 * above to the place it was left at. Lives as long as the page is open, because a list forgets its items when
 * they scroll away and a page when another one covers it; otherwise the remote stays where the viewer put it.
 */
class FocusClaim {
    /** The place that asks for the remote when it is there. */
    var next by mutableStateOf<Any?>(START)
        private set
    private var last: Any = START

    /** This place has it now. */
    fun claimed(place: Any) {
        last = place
        next = null
    }

    /** This place asks next, once: for when the control that has the remote is about to go away. */
    fun handTo(place: Any) {
        next = place
    }

    /** The control at `place` is gone: if the remote was there or on its way, it goes to another one. */
    fun moveFrom(place: Any, to: Any) {
        if ((next ?: last) == place) next = to
    }

    /** How often the viewer came back. */
    private var returns by mutableIntStateOf(0)
    val returned get() = returns > 0

    /** The page is on top again. */
    fun again() {
        next = last
        returns++
    }

    /** What the viewer left may be gone meanwhile, like a title taken off the list: then the remote starts over. */
    @Composable
    fun StartOverIfGone() {
        if (!window.isTv || !returned) return
        LaunchedEffect(returns) {
            delay(700)
            if (next == last) next = START
        }
    }
}

/** False on a page that is on its way out: it is still drawn, and must not take the remote back. */
val LocalOnTop = compositionLocalOf { true }

/** On a TV, gives the remote to what has just appeared, and again whenever `on` becomes true. */
@Composable
fun Modifier.takesFocus(on: Boolean = true): Modifier {
    if (!window.isTv) return this
    val ask = remember { FocusRequester() }
    val now = on && LocalOnTop.current
    LaunchedEffect(now) { if (now) runCatching { ask.requestFocus() } }
    return focusRequester(ask)
}

/** Makes a control, or a group of them, one of the places of a claim. */
@Composable
fun Modifier.claims(claim: FocusClaim, place: Any): Modifier {
    if (!window.isTv) return this
    val ask = remember { FocusRequester() }
    if (claim.next == place && LocalOnTop.current) LaunchedEffect(Unit) { runCatching { ask.requestFocus() } }
    return focusRequester(ask).onFocusChanged { if (it.hasFocus) claim.claimed(place) }
}

/** Text has nothing the remote could stop on. Where no control follows, up and down move the page itself. */
@Composable
fun Modifier.scrollsPastControls(page: ScrollableState, step: Dp = (window.height / 2f).dp): Modifier {
    if (!window.isTv) return this
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val by = with(LocalDensity.current) { step.toPx() }
    return onKeyEvent {
        val down = it.key == Key.DirectionDown
        if (it.type != KeyEventType.KeyDown || !down && it.key != Key.DirectionUp) return@onKeyEvent false
        if (focus.moveFocus(if (down) FocusDirection.Down else FocusDirection.Up)) return@onKeyEvent true
        if (!(if (down) page.canScrollForward else page.canScrollBackward)) return@onKeyEvent false
        scope.launch { page.animateScrollBy(if (down) by else -by) }
        true
    }
}
