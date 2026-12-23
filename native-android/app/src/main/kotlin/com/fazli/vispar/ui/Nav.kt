package com.fazli.vispar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.fazli.vispar.core.SIDE_RAIL_WIDTH
import com.fazli.vispar.core.Tab
import com.fazli.vispar.core.railMetrics

private val Tab.icon get() = when (this) {
    Tab.HOME -> Icons.HOME
    Tab.MOVIES -> Icons.FILM
    Tab.SERIES -> Icons.TV
    Tab.SEARCH -> Icons.SEARCH
    Tab.LIBRARY -> Icons.LIBRARY
    Tab.SETTINGS -> Icons.SETTINGS
}

/** Phones and upright tablets. Settings are in the header of the home page there. */
@Composable
fun BottomNav(current: Tab, onSelect: (Tab) -> Unit) {
    val line = colors.line
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.navBar)
            .drawBehind { drawLine(line, Offset(0f, 0.5.dp.toPx()), Offset(size.width, 0.5.dp.toPx()), 1.dp.toPx()) }
            .padding(start = 8.dp, end = 8.dp, top = 9.dp, bottom = maxOf(bottom, 12.dp)),
    ) {
        for (tab in Tab.entries.filter { it != Tab.SETTINGS }) {
            val active = tab == current
            val color = if (active) colors.accentText else colors.muted
            Box(Modifier.weight(1f)) {
                Focusable({ onSelect(tab) }, Modifier.fillMaxWidth().heightIn(min = 48.dp), ringRadius = 12.dp, role = Role.Tab, selected = active, label = tab.label, contentAlignment = Alignment.Center) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(tab.icon, 22, color)
                        Txt(tab.label, size = 11f, weight = if (active) 700 else 600, color = color, line = 1.3f)
                    }
                }
            }
        }
    }
}

/** Tablets held sideways and other wide windows. */
@Composable
fun TopNav(current: Tab, onSelect: (Tab) -> Unit, onSearch: (String) -> Unit, modifier: Modifier = Modifier) {
    val line = colors.line
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.bg)
            .drawBehind { drawLine(line, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx()) }
            .then(modifier)
            .padding(horizontal = window.gutter.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Focusable({ onSelect(Tab.HOME) }, ringRadius = 12.dp, label = "خانه") { Logo(34) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (tab in listOf(Tab.HOME, Tab.MOVIES, Tab.SERIES, Tab.LIBRARY)) {
                val active = tab == current
                Focusable(
                    { onSelect(tab) },
                    if (active) Modifier.background(colors.surface2, RoundedCornerShape(12.dp)) else Modifier,
                    ringRadius = 12.dp,
                    role = Role.Tab,
                    selected = active,
                    padding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) { Txt(tab.longLabel, size = 15f, weight = if (active) 700 else 600, color = if (active) colors.text else colors.text2) }
            }
        }
        Row(Modifier.weight(1f), Arrangement.spacedBy(10.dp, Alignment.End), Alignment.CenterVertically) {
            SearchBox(onSearch, Modifier.weight(1f, fill = false).width(380.dp))
            IconButton(Icons.SETTINGS, "تنظیمات", 46) { onSelect(Tab.SETTINGS) }
        }
    }
}

/** Opens the search page with what is written here. */
@Composable
private fun SearchBox(onSearch: (String) -> Unit, modifier: Modifier) {
    val field = rememberTextFieldState()
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        // The field draws no outline of its own, so focus shows on this border.
        modifier.height(46.dp).background(colors.surface, shape).outline(if (focused) colors.accent else colors.line, shape).padding(horizontal = 15.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.SEARCH, 18, colors.muted)
        BasicTextField(
            field,
            Modifier.weight(1f).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "جستجوی فیلم و سریال" },
            textStyle = letters(14f),
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Search),
            onKeyboardAction = {
                focus.clearFocus()
                onSearch(field.text.toString())
            },
            decorator = { letters ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (field.text.isEmpty()) Txt("جستجوی فیلم و سریال", Modifier.fillMaxWidth(), size = 14f, color = colors.muted, maxLines = 1)
                    letters()
                }
            },
        )
    }
}

@Composable
fun IconButton(icon: Icons, label: String, size: Int = 44, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Focusable(onClick, Modifier.size(size.dp).background(colors.surface, shape).outline(colors.line, shape), ringRadius = 14.dp, label = label, contentAlignment = Alignment.Center) {
        Icon(icon, 20)
    }
}

/** TVs: a bar at the right, where Persian starts, moved through with the remote. */
@Composable
fun SideRail(current: Tab, onSelect: (Tab) -> Unit) {
    val line = colors.line
    val m = railMetrics(window.height, Tab.entries.size)
    Column(
        Modifier
            .width(SIDE_RAIL_WIDTH.dp)
            .fillMaxHeight()
            .background(colors.bg)
            .drawBehind { drawLine(line, Offset(size.width - 0.5.dp.toPx(), 0f), Offset(size.width - 0.5.dp.toPx(), size.height), 1.dp.toPx()) }
            // The line takes 1 dp of the width.
            .padding(start = 1.dp)
            .padding(vertical = m.padV.dp),
        verticalArrangement = Arrangement.spacedBy(m.gap.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(bottom = (m.logoGap - m.gap).dp)) { LogoMark(m.logo, onDark = true) }
        for (tab in Tab.entries) {
            val active = tab == current
            Focusable(
                { onSelect(tab) },
                Modifier.width(88.dp).height(m.item.dp).then(if (active) Modifier.background(colors.accentSoft, RoundedCornerShape(16.dp)) else Modifier),
                role = Role.Tab,
                selected = active,
                label = tab.label,
                contentAlignment = Alignment.Center,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(tab.icon, 26, if (active) colors.accentText else colors.text2)
                    Txt(tab.label, size = 12f, weight = if (active) 800 else 600, color = if (active) colors.accentText else colors.text2, line = 1.3f)
                }
            }
        }
    }
}
