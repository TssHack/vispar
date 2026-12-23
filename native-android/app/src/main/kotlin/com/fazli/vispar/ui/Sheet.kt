package com.fazli.vispar.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.fazli.vispar.R

private val Veil = Color(0xFF040407)

/**
 * What lies over the page: a veil that closes it, and the panel. It has insets of its own, so read those of the
 * page outside. `closes`: whether `onClose` does that now.
 */
@Composable
fun SheetWindow(onClose: () -> Unit, fade: Boolean, veil: Float, closes: Boolean = true, panel: @Composable BoxScope.() -> Unit) {
    val dark = colors.dark
    val close by rememberUpdatedState(onClose)
    val page = LocalActivity.current?.window
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        SideEffect {
            val sheet = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            // The veil below is the only one, and it moves with the sheet.
            sheet.setDimAmount(0f)
            sheet.setWindowAnimations(if (fade) R.style.SheetFade else R.style.SheetSlide)
            // A window of its own has bars of its own: they look like those of the page, and stay away over a film in full screen.
            val below = page?.let { WindowCompat.getInsetsController(it, it.decorView) }
            WindowCompat.getInsetsController(sheet, view).apply {
                isAppearanceLightStatusBars = below?.isAppearanceLightStatusBars ?: !dark
                isAppearanceLightNavigationBars = below?.isAppearanceLightNavigationBars ?: !dark
                val bars = WindowInsetsCompat.Type.statusBars()
                if (page != null && ViewCompat.getRootWindowInsets(page.decorView)?.isVisible(bars) == false) {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(bars)
                }
            }
        }
        Box(Modifier.fillMaxSize()) {
            // Not focusable: a remote would stop on it.
            Box(
                Modifier
                    .matchParentSize()
                    .background(Veil.copy(alpha = veil))
                    .pointerInput(Unit) { detectTapGestures { close() } }
                    .semantics {
                        if (!closes) return@semantics
                        contentDescription = "بستن"
                        onClick {
                            close()
                            true
                        }
                    },
            )
            panel()
        }
    }
}

/** The handle at the top of a sheet that comes from below. */
@Composable
fun ColumnScope.SheetHandle(below: Dp) = Box(Modifier.align(Alignment.CenterHorizontally).padding(bottom = below).size(40.dp, 5.dp).background(colors.lineStrong, RoundedCornerShape(3.dp)))

@Composable
fun CloseButton(onClose: () -> Unit) = Focusable(onClose, Modifier.size(44.dp).background(colors.surface2, RoundedCornerShape(14.dp)), ringRadius = 14.dp, label = "بستن", contentAlignment = Alignment.Center) {
    Icon(Icons.CLOSE, 18)
}

/** A sheet over the page: from below on phones, at the side where Persian starts on wide windows and TVs. */
@Composable
fun Sheet(title: String, onClose: () -> Unit, actions: @Composable RowScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val side = window.isWide || window.isTv
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    SheetWindow(onClose, fade = side, veil = 0.7f) {
        val shape = if (side) RoundedCornerShape(0.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(if (side) Alignment.TopStart else Alignment.BottomCenter)
                .then(if (side) Modifier.width(440.dp).fillMaxHeight() else Modifier.fillMaxWidth().heightIn(max = (window.height * 0.9f).dp))
                .background(colors.surface, shape)
                // A tap beside a control must not reach the veil.
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(top = if (side) top + 20.dp else 12.dp),
        ) {
            if (!side) SheetHandle(8.dp)
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt(title, Modifier.weight(1f).semantics { heading() }, size = 20f, weight = 800)
                CloseButton(onClose)
            }
            Column(
                Modifier.weight(1f, fill = side).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
                content = content,
            )
            val line = colors.line
            Row(
                Modifier
                    .fillMaxWidth()
                    .drawBehind { drawLine(line, Offset(0f, 0.5.dp.toPx()), Offset(size.width, 0.5.dp.toPx()), 1.dp.toPx()) }
                    .padding(start = 16.dp, end = 16.dp, top = 17.dp, bottom = 16.dp + bottom),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                content = actions,
            )
        }
    }
}
