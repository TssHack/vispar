package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fazli.vispar.copy

private val Bright = Color(0xFFF4F1EA)

@Composable
private fun CrashButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, first: Boolean = false) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .border(3.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(22.dp))
            .padding(6.dp)
            .onFocusChanged { focused = it.isFocused }
            .background(if (first) Color(0xFFF2B544) else Color.White.copy(alpha = 0.08f), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 22.dp),
        Alignment.Center,
    ) { BasicText(label, style = TextStyle(if (first) Color(0xFF140E04) else Bright, 15.sp, FontWeight.ExtraBold)) }
}

/**
 * After a crash. It uses neither the theme nor the settings of the app, because the fault may be in exactly those:
 * the colours are those of the dark theme, and the letters those of the device.
 */
@Composable
fun CrashScreen(details: String, onAgain: () -> Unit) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color(0xFF08080C)).padding(24.dp), Alignment.Center) {
        Column(Modifier.widthIn(max = 560.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
            BasicText("مشکلی پیش آمد", style = TextStyle(Bright, 22.sp, FontWeight.ExtraBold, textAlign = TextAlign.Center))
            BasicText(
                "ویسپار دفعه‌ی قبل ناگهان بسته شد. دوباره امتحان کنید؛ اگر تکرار شد، جزئیات را کپی کنید و گزارش دهید.",
                style = TextStyle(Color(0xFFC9C5D3), 14.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, textDirection = TextDirection.Rtl),
            )
            BasicText(
                details.lines().take(4).joinToString("\n"),
                Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(14.dp)).padding(12.dp),
                TextStyle(Color(0xFF8E8A9E), 11.sp, lineHeight = 17.sp, textAlign = TextAlign.Left, textDirection = TextDirection.Ltr),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CrashButton("تلاش دوباره", onAgain, Modifier.focusRequester(first), first = true)
                CrashButton(if (copied) "کپی شد" else "کپی جزئیات", { copied = copy(context, details) })
            }
        }
    }
}
