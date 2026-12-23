package com.fazli.vispar.ui

import android.icu.text.DateFormat
import android.icu.util.ULocale
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.fazli.vispar.BuildConfig
import com.fazli.vispar.Outside
import com.fazli.vispar.Updates
import com.fazli.vispar.core.cleanNotes
import com.fazli.vispar.core.parseTime
import java.util.Date
import java.util.Locale

/** As "۱ دی ۱۴۰۵", or nothing. */
private fun persianDay(time: String): String {
    val ms = parseTime(time) ?: return ""
    return DateFormat.getInstanceForSkeleton("yMMMMd", ULocale("fa_IR@calendar=persian")).format(Date(ms))
}

/** The newer version: what is new in it, and its file. */
@Composable
fun UpdateSheet(updates: Updates, outside: Outside) {
    val state by updates.value.collectAsStateWithLifecycle()
    val (release, required) = state.offer ?: return
    if (!state.open) return
    val centered = window.isWide || window.isTv
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val notes = remember(release.body) { cleanNotes(release.body) }
    val day = remember(release.publishedAt) { persianDay(release.publishedAt) }
    val file = remember(release) { updates.file(release) }
    val scroll = rememberScrollState()
    SheetWindow(updates::dismiss, fade = true, veil = 0.72f, closes = !required || state.tried) {
        val shape = if (centered) RoundedCornerShape(28.dp) else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                // The only way for a remote to read all of it.
                .scrollsPastControls(scroll, 150.dp)
                .align(if (centered) Alignment.Center else Alignment.BottomCenter)
                .then(if (centered) Modifier.width(520.dp) else Modifier.fillMaxWidth())
                .heightIn(max = (window.height * 0.86f).dp)
                .background(colors.surface, shape)
                .outline(colors.line, shape)
                .pointerInput(Unit) { detectTapGestures {} }
                .padding(start = 21.dp, end = 21.dp, top = 21.dp, bottom = 21.dp + if (centered) 0.dp else bottom),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).background(Color(0xFF08080C), RoundedCornerShape(16.dp)), Alignment.Center) { LogoMark(40, onDark = true) }
                Column(Modifier.weight(1f)) {
                    Txt(if (required) "برای ادامه، ویسپار را به‌روز کنید" else "نسخه‌ی جدید ویسپار آماده است", Modifier.fillMaxWidth().semantics { heading() }, size = 18f, weight = 800)
                    val facts = listOf(format.version(release.tagName), "نسخه‌ی فعلی ${format.version(BuildConfig.VERSION_NAME)}", day)
                    Txt(facts.filter { it.isNotEmpty() }.joinToString(" · "), Modifier.fillMaxWidth(), size = 12f, color = colors.muted)
                }
                if (!required) {
                    Focusable(updates::dismiss, Modifier.size(44.dp).background(colors.surface2, RoundedCornerShape(14.dp)), ringRadius = 14.dp, label = "بستن", contentAlignment = Alignment.Center) {
                        Icon(Icons.CLOSE, 18)
                    }
                }
            }
            if (notes.isNotEmpty()) {
                // Only this part gives way on a short screen: the buttons below always stay in view.
                Box(Modifier.weight(1f, fill = false).heightIn(max = 340.dp).clip(RoundedCornerShape(16.dp)).verticalScroll(scroll)) {
                    Column(Modifier.fillMaxWidth().background(colors.surface2, RoundedCornerShape(16.dp)).padding(14.dp), Arrangement.spacedBy(6.dp)) {
                        Txt("تغییرات این نسخه", Modifier.fillMaxWidth(), size = 13f, weight = 700, color = colors.text2)
                        Txt(notes, Modifier.fillMaxWidth(), size = 14f, color = colors.text2, line = 1.9f)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val size = file?.size?.takeIf { it > 0 }?.let { " · ${format.num("%.1f".format(Locale.US, it / 1_048_576.0))} مگابایت" }.orEmpty()
                Button(
                    { updates.install(outside) },
                    Modifier.takesFocus().fillMaxWidth(),
                    text = if (file == null) "مشاهده در گیت‌هاب" else "دانلود برای اندروید$size",
                    icon = Icons.DOWNLOAD,
                    large = true,
                )
                when {
                    !required -> WrapRow(Modifier.fillMaxWidth(), grow = { true }) {
                        Button(updates::dismiss, text = "بعداً", look = ButtonLook.SURFACE)
                        Button(updates::skip, text = "رد شدن از این نسخه", look = ButtonLook.GHOST)
                    }
                    // The download may fail or need another app to install: nobody stays locked out of what they have.
                    state.tried -> Button(updates::dismiss, Modifier.fillMaxWidth(), text = "فعلاً ادامه می‌دهم", look = ButtonLook.GHOST)
                }
            }
        }
    }
}
