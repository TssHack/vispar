package com.fazli.vispar.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.fazli.vispar.R
import com.fazli.vispar.core.Format
import com.fazli.vispar.core.Settings
import com.fazli.vispar.core.WindowLayout

/** The colours of `src/theme/tokens.ts`. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val text2: Color,
    val muted: Color,
    val line: Color,
    val lineStrong: Color,
    val accent: Color,
    val onAccent: Color,
    /** For text and icons; darker in the light theme, to stay readable. */
    val accentText: Color,
    val accentSoft: Color,
    val imdb: Color = Color(0xFFF5C518),
    val onImdb: Color = Color.Black,
    val navBar: Color,
    val chipActiveBg: Color,
    val chipActiveText: Color,
    val danger: Color,
)

private val Dark = Palette(
    dark = true,
    bg = Color(0xFF08080C),
    surface = Color(0xFF111118),
    surface2 = Color(0xFF1A1A24),
    text = Color(0xFFF4F1EA),
    text2 = Color(0xFFC9C5D3),
    muted = Color(0xFF8E8A9E),
    line = Color.White.copy(alpha = 0.08f),
    lineStrong = Color.White.copy(alpha = 0.16f),
    accent = Color(0xFFF2B544),
    onAccent = Color(0xFF140E04),
    accentText = Color(0xFFF2B544),
    accentSoft = Color(0xFFF2B544).copy(alpha = 0.16f),
    navBar = Color(0xFF0A0A0F).copy(alpha = 0.94f),
    chipActiveBg = Color(0xFFF4F1EA),
    chipActiveText = Color(0xFF08080C),
    danger = Color(0xFFFF6B6B),
)

private val Ink = Color(0xFF16141C)
private val Light = Palette(
    dark = false,
    bg = Color(0xFFF7F5F0),
    surface = Color.White,
    surface2 = Color(0xFFEDEAE3),
    text = Ink,
    text2 = Color(0xFF4A4656),
    muted = Color(0xFF6B6778),
    line = Ink.copy(alpha = 0.08f),
    lineStrong = Ink.copy(alpha = 0.16f),
    accent = Color(0xFFF2B544),
    onAccent = Color(0xFF140E04),
    accentText = Color(0xFF865600),
    accentSoft = Color(0xFFF2B544).copy(alpha = 0.22f),
    navBar = Color.White.copy(alpha = 0.94f),
    chipActiveBg = Ink,
    chipActiveText = Color(0xFFF7F5F0),
    danger = Color(0xFFC62828),
)

class Accent(val key: String, val label: String, val accent: Color, val onAccent: Color, val onDark: Color, val onLight: Color, val soft: Float)

val Accents = listOf(
    Accent("amber", "کهربایی", Color(0xFFF2B544), Color(0xFF140E04), Color(0xFFF2B544), Color(0xFF865600), 0.18f),
    Accent("coral", "مرجانی", Color(0xFFFF7A59), Color(0xFF1A0905), Color(0xFFFF8F72), Color(0xFFA73A1A), 0.18f),
    Accent("teal", "فیروزه‌ای", Color(0xFF3FC9BE), Color(0xFF021614), Color(0xFF5ED6CC), Color(0xFF006E66), 0.18f),
    Accent("violet", "بنفش", Color(0xFFA78BFA), Color(0xFF120A24), Color(0xFFB8A1FB), Color(0xFF6239D6), 0.2f),
    Accent("rose", "صورتی", Color(0xFFF472B6), Color(0xFF22061A), Color(0xFFF78CC4), Color(0xFFAE2169), 0.18f),
)

/** Pictures always lie under the same dark veil, whatever the theme. */
object Cinema {
    val scrim = Color(0xFF08080C)
    val onImage = Color(0xFFF4F1EA)
    val onImage2 = Color(0xFFD9D5E0)
}

/** Behind a poster that is loading or missing, picked by the title's number. */
private val PosterTints = listOf(
    0xFF5B3A29 to 0xFF0B0A0F, 0xFF1F3A4A to 0xFF08090D, 0xFF4A2340 to 0xFF0B080D,
    0xFF2E4030 to 0xFF08090A, 0xFF3B3352 to 0xFF08080C, 0xFF5A2A22 to 0xFF08080C,
).map { (a, b) -> Color(a) to Color(b) }

fun posterTint(id: Long): Pair<Color, Color> = PosterTints[(Math.abs(id) % PosterTints.size).toInt()]

val Arad = FontFamily(
    Font(R.font.arad_regular, FontWeight.Normal),
    Font(R.font.arad_medium, FontWeight.Medium),
    Font(R.font.arad_semibold, FontWeight.SemiBold),
    Font(R.font.arad_bold, FontWeight.Bold),
    Font(R.font.arad_extrabold, FontWeight.ExtraBold),
)

@OptIn(ExperimentalFoundationApi::class)
private val JustVisible = object : BringIntoViewSpec {}

private val LocalColors = staticCompositionLocalOf { Dark }
private val LocalFormat = staticCompositionLocalOf { Format() }
private val LocalWindow = staticCompositionLocalOf<WindowLayout> { error("no window") }
private val LocalStill = staticCompositionLocalOf { false }

/** Whether something lies between the status bar and the pages. */
val LocalUnderStrip = staticCompositionLocalOf { false }

/** How much room a page leaves for the status bar. */
val statusBar: Dp
    @Composable
    get() = if (LocalUnderStrip.current) 0.dp else WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

val colors: Palette
    @Composable @ReadOnlyComposable
    get() = LocalColors.current

/** Numbers in the digits the viewer chose. */
val format: Format
    @Composable @ReadOnlyComposable
    get() = LocalFormat.current

val window: WindowLayout
    @Composable @ReadOnlyComposable
    get() = LocalWindow.current

/** Whether to leave animations out: asked for in the settings or on the device. */
val reducedMotion: Boolean
    @Composable @ReadOnlyComposable
    get() = LocalStill.current

/** `preference`: system, dark or light. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VisparTheme(preference: String, settings: Settings, layout: WindowLayout, deviceStill: Boolean, content: @Composable () -> Unit) {
    val dark = if (preference == "system") isSystemInDarkTheme() else preference == "dark"
    val palette = remember(dark, settings.accent) {
        val accent = Accents.find { it.key == settings.accent } ?: Accents.first()
        (if (dark) Dark else Light).copy(
            accent = accent.accent,
            onAccent = accent.onAccent,
            accentText = if (dark) accent.onDark else accent.onLight,
            accentSoft = accent.accent.copy(alpha = accent.soft),
        )
    }
    val numbers = remember(settings.digits) { Format(latin = settings.digits == "en") }
    CompositionLocalProvider(
        LocalColors provides palette,
        LocalFormat provides numbers,
        LocalWindow provides layout,
        LocalStill provides (settings.reduceMotion || deviceStill),
        // The app is Persian, whatever the language of the device.
        LocalLayoutDirection provides LayoutDirection.Rtl,
        // On TVs Compose keeps the focused control at a third of the page; pages here move only as far as needed.
        LocalBringIntoViewSpec provides JustVisible,
        content = content,
    )
}
