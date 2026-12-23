package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.VisparApp

/** The newest message of the owner that does not open by itself, until it is closed. */
@Composable
fun NoticeCard(app: VisparApp, claim: FocusClaim, follow: (String) -> Unit) {
    val feed by app.notices.feed.collectAsStateWithLifecycle()
    val seen by app.notices.seen.value.collectAsStateWithLifecycle()
    val notice = app.notices.live(feed).find { !it.popup && it.id !in seen.closed } ?: return
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = window.gutter.dp, vertical = 12.dp)
            .background(colors.surface, shape)
            .outline(colors.lineStrong, shape)
            .padding(15.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive },
        Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.BELL, 20, colors.accentText)
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Txt(notice.title, Modifier.fillMaxWidth(), size = 15f, weight = 800)
            Txt(notice.body, Modifier.fillMaxWidth(), size = 13f, color = colors.text2, line = 1.8f)
            notice.url?.let { url -> Box(Modifier.padding(top = 8.dp)) { Button({ follow(url) }, text = notice.button ?: "مشاهده") } }
        }
        // Easy to hit, but it takes only the room of a smaller one: the rest lies over the edge of the card.
        Box(
            Modifier.layout { button, limits ->
                val placed = button.measure(limits)
                val over = 8.dp.roundToPx()
                layout(placed.width - over, placed.height - over) { placed.placeRelative(0, -over) }
            },
        ) {
            val close = {
                // The remote is on the card, which goes away.
                claim.handTo(START)
                app.notices.close(notice.id)
            }
            Focusable(close, Modifier.size(44.dp), ringRadius = 14.dp, label = "بستن پیام", contentAlignment = Alignment.Center) { Icon(Icons.CLOSE, 18) }
        }
    }
}
