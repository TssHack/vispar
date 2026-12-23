package com.fazli.vispar.ui

import android.graphics.drawable.Drawable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.fazli.vispar.Outside
import com.fazli.vispar.core.AppKind
import com.fazli.vispar.core.appsFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A film that waits for the viewer to say who gets it. `own`: plays it here. */
class Handing(val kind: AppKind, val url: String, val title: String, val own: (() -> Unit)? = null)

@Composable
private fun AppRow(icon: Icons, title: String, onClick: () -> Unit, sub: String? = null, picture: Drawable? = null, badge: String? = null, first: Boolean = false) = Focusable(
    onClick,
    (if (first) Modifier.takesFocus() else Modifier).fillMaxWidth().heightIn(min = 56.dp).background(colors.surface2, RoundedCornerShape(14.dp)),
    ringRadius = 14.dp,
    label = if (sub == null) title else "$title، $sub",
    padding = PaddingValues(horizontal = 12.dp),
    contentAlignment = Alignment.CenterStart,
) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(colors.surface), Alignment.Center) {
            if (picture != null) AsyncImage(picture, null, Modifier.size(36.dp)) else Icon(icon, 18)
        }
        Column(Modifier.weight(1f)) {
            Txt(title, Modifier.fillMaxWidth(), size = 14f, weight = 700)
            if (sub != null) Txt(sub, Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
        }
        if (badge != null) Txt(badge, Modifier.background(colors.accentSoft, CircleShape).padding(horizontal = 8.dp), size = 11f, weight = 700, color = colors.accentText)
    }
}

/** "Play with…" and "download with…": from below on phones, in the middle on wide windows and TVs. `keepChoice`: from now on, without asking. */
@Composable
fun AppsSheet(what: Handing, outside: Outside, keepChoice: (mode: String) -> Unit, onClose: () -> Unit) {
    val tv = window.isTv
    val centered = window.isWide || tv
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val player = what.kind == AppKind.PLAYER
    val installed by produceState(outside.known) { value = withContext(Dispatchers.IO) { outside.installed() } }
    var keep by remember { mutableStateOf(false) }
    // Before the action: a player that opens takes the app out of sight.
    fun pick(mode: String? = null, act: () -> Unit): () -> Unit = {
        if (keep && mode != null) keepChoice(mode)
        onClose()
        act()
    }
    SheetWindow(onClose, fade = centered, veil = 0.72f) {
        val shape = if (centered) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .align(if (centered) Alignment.Center else Alignment.BottomCenter)
                .then(if (centered) Modifier.width(520.dp) else Modifier.fillMaxWidth())
                .heightIn(max = (window.height * 0.88f).dp)
                .background(colors.surface, shape)
                // A tap beside a control must not reach the veil.
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp + if (centered) 0.dp else bottom),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!centered) SheetHandle(0.dp)
            Column {
                Txt(if (player) "پخش با…" else "دانلود با…", Modifier.fillMaxWidth().semantics { heading() }, size = 18f, weight = 800)
                Txt(what.title, Modifier.fillMaxWidth(), size = 12f, color = colors.muted, maxLines = 1)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                what.own?.let { AppRow(Icons.PLAY, "پخش داخل برنامه", pick("internal", it), first = tv) }
                appsFor(what.kind, tv, installed.keys).forEachIndexed { i, app ->
                    val there = app.id in installed
                    // The remote stays on its app when the list is sorted again.
                    key(app.id) {
                        AppRow(
                            if (player) Icons.PLAY else Icons.DOWNLOAD,
                            app.name,
                            pick(app.id) { outside.open(app, what.url, what.title) },
                            if (there) null else "نصب نیست؛ صفحه‌ی دانلودش باز می‌شود",
                            installed[app.id],
                            if (there) "نصب‌شده" else null,
                            first = tv && i == 0 && what.own == null,
                        )
                    }
                }
                if (player) {
                    AppRow(Icons.TV, "سایر برنامه‌ها", pick { outside.play(what.url, what.title) }, "انتخاب از برنامه‌های نصب‌شده")
                } else {
                    AppRow(Icons.GLOBE, "مرورگر / مدیر دانلود سیستم", pick("system") { outside.download(what.url) })
                }
                AppRow(Icons.SHARE, "اشتراک‌گذاری لینک", pick { outside.share(what.url, what.title) }, "ارسال به هر برنامه‌ای")
                AppRow(Icons.CHECK, "کپی لینک", pick { outside.copy(what.url) })
            }
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Txt("انتخابم را به خاطر بسپار", size = 13f, color = colors.text2)
                Toggle(keep, { keep = it }, "انتخابم را به خاطر بسپار")
            }
        }
    }
}
