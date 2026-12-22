package com.fazli.vispar.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Short messages at the bottom of the screen. A new one takes the place of the one before. */
class Toaster {
    class Message(val text: String, val icon: Icons?, val ms: Long)

    var shown by mutableStateOf<Message?>(null)
        private set

    fun show(text: String, icon: Icons? = null, ms: Long = 2600) {
        shown = Message(text, icon, ms)
    }

    /** Gone, unless a newer one is there. */
    fun done(message: Message) {
        if (shown === message) shown = null
    }
}

@Composable
fun BoxScope.ToastHost(toaster: Toaster) {
    val opacity = remember { Animatable(0f) }
    val message = toaster.shown ?: return
    LaunchedEffect(message) {
        launch { opacity.animateTo(1f, tween(160)) }
        delay(message.ms)
        opacity.animateTo(0f, tween(200))
        toaster.done(message)
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = bottom + 96.dp).graphicsLayer { alpha = opacity.value }) {
        Row(
            Modifier
                .widthIn(max = 520.dp)
                .background(colors.text, RoundedCornerShape(16.dp))
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (message.icon != null) Icon(message.icon, 18, colors.bg)
            Txt(message.text, Modifier.weight(1f, fill = false), size = 13f, weight = 600, color = colors.bg)
        }
    }
}
