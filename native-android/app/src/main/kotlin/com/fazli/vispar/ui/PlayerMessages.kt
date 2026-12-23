package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.PlaybackHint

private val Words = Color(0xFFF4F1EA)

/** Offers to go on where the viewer stopped last time. */
@Composable
fun BoxScope.ResumePrompt(position: Double, sizes: PlayerSizes, onResume: () -> Unit, onStart: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier
            .align(Alignment.TopCenter)
            .padding(top = sizes.top + 64.dp)
            .background(Color(0xFF111118).copy(alpha = 0.95f), shape)
            .outline(Color.White.copy(alpha = 0.1f), shape)
            // A tap beside a button must not hide the controls.
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 15.dp, vertical = 11.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.HISTORY, 20, colors.accent)
        Txt("از ${format.clock(position)} ادامه بدهم؟", Modifier.weight(1f, fill = false), 13f, 600, Words)
        Button(onResume, Modifier.takesFocus(), "ادامه")
        Button(onStart, text = "از اول", look = ButtonLook.ON_IMAGE)
    }
}

/** Nothing can be tapped behind it. */
private fun Modifier.covers() = pointerInput(Unit) { detectTapGestures { } }

@Composable
fun PlaybackFailed(
    hint: PlaybackHint,
    report: String,
    sizes: PlayerSizes,
    onRetry: () -> Unit,
    /** Another quality, by its name. */
    other: Pair<String, () -> Unit>?,
    onOtherPlayer: () -> Unit,
    onCopy: () -> Unit,
    onBack: () -> Unit,
) = Column(
    Modifier
        .fillMaxSize()
        .background(Color(0xFF090B10))
        .covers()
        .verticalScroll(rememberScrollState())
        .padding(start = sizes.side, end = sizes.side, top = sizes.top, bottom = sizes.bottom),
    Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    Alignment.CenterHorizontally,
) {
    Icon(Icons.ALERT, 36, Words)
    Txt(hint.title, size = 17f, weight = 800, color = Words, align = TextAlign.Center)
    Txt(hint.body, Modifier.widthIn(max = 560.dp), 13f, color = Color(0xFFC9C5D3), align = TextAlign.Center)
    SelectionContainer { Txt(report, Modifier.widthIn(max = 640.dp), 11f, color = Color(0xFF8E8A9E), maxLines = 7, align = TextAlign.Center, direction = TextDirection.Ltr) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onRetry, Modifier.takesFocus(), "تلاش دوباره برای پخش")
        if (other != null) Button(other.second, text = "امتحان با ${other.first}")
        Button(onOtherPlayer, text = "پخش با پلیر دیگر", icon = Icons.EXTERNAL, look = ButtonLook.ON_IMAGE)
        Button(onCopy, text = "کپی جزئیات خطا", icon = Icons.LINK, look = ButtonLook.ON_IMAGE)
        Button(onBack, text = "بازگشت", look = ButtonLook.ON_IMAGE)
    }
}

/** After the last picture. `next`: the name of the next episode. `countdown`: it starts by itself in so many seconds. */
@Composable
fun PlaybackEnded(next: String?, countdown: Int?, onNext: () -> Unit, onCancel: () -> Unit, onAgain: () -> Unit, onBack: () -> Unit) = Column(
    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.75f)).covers().padding(24.dp),
    Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    Alignment.CenterHorizontally,
) {
    if (next == null) {
        Txt("پایان", size = 18f, weight = 800, color = Words)
    } else {
        Txt("قسمت بعد", size = 13f, color = Color(0xFFC9C5D3))
        Txt(next, size = 18f, weight = 800, color = Words, align = TextAlign.Center)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (next == null) {
            Button(onAgain, Modifier.takesFocus(), "پخش دوباره", Icons.REWIND)
            Button(onBack, text = "بازگشت", look = ButtonLook.ON_IMAGE)
        } else {
            Button(onNext, Modifier.takesFocus(), if (countdown == null) "پخش قسمت بعد" else "پخش در ${format.num(countdown)}", Icons.NEXT)
            Button(if (countdown == null) onBack else onCancel, text = if (countdown == null) "بازگشت" else "لغو", look = ButtonLook.ON_IMAGE)
        }
    }
}
