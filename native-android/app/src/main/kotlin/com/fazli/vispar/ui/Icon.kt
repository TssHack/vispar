package com.fazli.vispar.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

class IconPart(private val data: String, val stroked: Boolean, val filled: Boolean) {
    val path: Path by lazy { PathParser().parsePathString(data).toPath() }
}

private fun s(d: String) = IconPart(d, stroked = true, filled = false)
private fun f(d: String) = IconPart(d, stroked = false, filled = true)
private fun b(d: String) = IconPart(d, stroked = true, filled = true)

/** The icons of `src/components/Icon.tsx`, on a grid of 24. */
enum class Icons(vararg val parts: IconPart) {
    HOME(s("M3 10.5 12 3l9 7.5V20a1 1 0 0 1-1 1h-5v-6h-6v6H4a1 1 0 0 1-1-1z")),
    FILM(s("M6 3h12a3 3 0 0 1 3 3v12a3 3 0 0 1 -3 3h-12a3 3 0 0 1 -3 -3v-12a3 3 0 0 1 3 -3Z"), s("M7.5 3v18M16.5 3v18M3 12h18")),
    TV(s("M5 7h14a3 3 0 0 1 3 3v8a3 3 0 0 1 -3 3h-14a3 3 0 0 1 -3 -3v-8a3 3 0 0 1 3 -3Z"), s("m17 2-5 5-5-5")),
    SEARCH(s("M4 11a7 7 0 1 0 14 0a7 7 0 1 0 -14 0Z"), s("m20 20-3.5-3.5")),
    SETTINGS(s("M4 6h9M18 6h2M4 12h3M12 12h8M4 18h11"), s("M13.5 6a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z"), s("M7.5 12a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z"), s("M15.5 18a2 2 0 1 0 4 0a2 2 0 1 0 -4 0Z")),
    DOWNLOAD(s("M12 4v11M7.5 10.5 12 15l4.5-4.5M5 20h14")),
    CHEVRON_LEFT(s("m15 6-6 6 6 6")),
    BACK(s("M5 12h14m-6-6 6 6-6 6")),
    SHARE(s("M12 3v12M7 8l5-5 5 5M5 14v6h14v-6")),
    CLOSE(s("M6 6l12 12M18 6 6 18")),
    PLAY(f("M7 4.5v15l13-7.5z")),
    STAR(f("m12 3 2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z")),
    GITHUB(s("M9 19c-4 1.5-4-2-6-2.5M15 21v-3.5c0-1 .1-1.4-.5-2 2.8-.3 5.5-1.4 5.5-6a4.6 4.6 0 0 0-1.3-3.2 4.2 4.2 0 0 0-.1-3.2s-1.1-.3-3.5 1.3a12 12 0 0 0-6.2 0C6.5 2.8 5.4 3.1 5.4 3.1a4.2 4.2 0 0 0-.1 3.2A4.6 4.6 0 0 0 4 9.5c0 4.6 2.7 5.7 5.5 6-.6.6-.6 1.2-.5 2V21")),
    GLOBE(s("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0Z"), s("M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18")),
    REFRESH(s("M20 11a8 8 0 1 0-2.3 5.7M20 4v7h-7")),
    CHECK(s("m5 12 4.5 4.5L19 7")),
    ALERT(s("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0Z"), s("M12 7.5v5.5M12 16.5h.01")),
    PAUSE(f("M7.2 4.5h1.6a1.2 1.2 0 0 1 1.2 1.2v12.6a1.2 1.2 0 0 1 -1.2 1.2h-1.6a1.2 1.2 0 0 1 -1.2 -1.2v-12.6a1.2 1.2 0 0 1 1.2 -1.2Z"), f("M15.2 4.5h1.6a1.2 1.2 0 0 1 1.2 1.2v12.6a1.2 1.2 0 0 1 -1.2 1.2h-1.6a1.2 1.2 0 0 1 -1.2 -1.2v-12.6a1.2 1.2 0 0 1 1.2 -1.2Z")),
    REWIND(s("M4 12a8 8 0 1 0 2.4-5.7"), s("M4 4v4.5h4.5")),
    FORWARD(s("M20 12a8 8 0 1 1-2.4-5.7"), s("M20 4v4.5h-4.5")),
    FULLSCREEN(s("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5")),
    FULLSCREEN_EXIT(s("M9 4v5H4M15 4v5h5M9 20v-5H4M15 20v-5h5")),
    GAUGE(s("M4.5 17a8.5 8.5 0 1 1 15 0"), s("m12 14 4-5")),
    LAYERS(s("m12 3 9 5-9 5-9-5 9-5ZM3 13l9 5 9-5")),
    SUBTITLES(s("M3 5.5h18v13H3z"), s("M6.5 11h5M6.5 14h11M14 11h3.5")),
    MORE(f("M3.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z"), f("M10.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z"), f("M17.2 12a1.8 1.8 0 1 0 3.6 0a1.8 1.8 0 1 0 -3.6 0Z")),
    BOOKMARK(s("M6 4h12v17l-6-4-6 4V4Z")),
    BOOKMARK_FILLED(b("M6 4h12v17l-6-4-6 4V4Z")),
    VOLUME(s("M4 9.5h3.5L12 5v14l-4.5-4.5H4v-5Z"), s("M15.5 9a4.5 4.5 0 0 1 0 6M18.5 6.5a8 8 0 0 1 0 11")),
    MUTE(s("M4 9.5h3.5L12 5v14l-4.5-4.5H4v-5Z"), s("m16 9.5 5 5M21 9.5l-5 5")),
    NEXT(f("M5 5v14l10-7z"), f("M17.5 5h0.5a1 1 0 0 1 1 1v12a1 1 0 0 1 -1 1h-0.5a1 1 0 0 1 -1 -1v-12a1 1 0 0 1 1 -1Z")),
    TRASH(s("M4 7h16M9 7V4h6v3M6.5 7l1 13h9l1-13M10 11v6M14 11v6")),
    SORT(s("M7 4v16M3.5 16.5 7 20l3.5-3.5M17 20V4M13.5 7.5 17 4l3.5 3.5")),
    FILTER(s("M3.5 5h17l-6.5 8v5.5l-4 2V13L3.5 5Z")),
    HISTORY(s("M4 12a8 8 0 1 0 2.4-5.7M4 4v4.5h4.5"), s("M12 8v4.5l3 2")),
    EXTERNAL(s("M14 4h6v6M20 4l-9 9M18 14v5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h5")),
    MOON(s("M20 14.5A8.5 8.5 0 0 1 9.5 4a8.5 8.5 0 1 0 10.5 10.5Z")),
    PIP(s("M5 4.5h14a2.5 2.5 0 0 1 2.5 2.5v10a2.5 2.5 0 0 1 -2.5 2.5h-14a2.5 2.5 0 0 1 -2.5 -2.5v-10a2.5 2.5 0 0 1 2.5 -2.5Z"), f("M13.2 11.5h4.6a1.2 1.2 0 0 1 1.2 1.2v3.1a1.2 1.2 0 0 1 -1.2 1.2h-4.6a1.2 1.2 0 0 1 -1.2 -1.2v-3.1a1.2 1.2 0 0 1 1.2 -1.2Z")),
    LIBRARY(s("M4 4h2.5a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-2.5a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1Z"), s("M10.5 4h2.5a1 1 0 0 1 1 1v14a1 1 0 0 1 -1 1h-2.5a1 1 0 0 1 -1 -1v-14a1 1 0 0 1 1 -1Z"), s("m16 5.2 4.3-1.2 3 15.5-4.3 1.2z")),
    PALETTE(s("M12 3a9 9 0 1 0 0 18c1.2 0 2-.8 2-1.8 0-.5-.2-.9-.5-1.3-.3-.4-.5-.8-.5-1.3 0-1 .8-1.6 1.8-1.6H17a4 4 0 0 0 4-4C21 6.6 17 3 12 3Z"), f("M6.2 11a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0Z"), f("M9.2 7.3a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0Z"), f("M13.7 7.5a1.3 1.3 0 1 0 2.6 0a1.3 1.3 0 1 0 -2.6 0Z")),
    LINK(s("M10 14a4.5 4.5 0 0 0 6.4 0l3-3a4.5 4.5 0 0 0-6.4-6.4l-1 1M14 10a4.5 4.5 0 0 0-6.4 0l-3 3a4.5 4.5 0 0 0 6.4 6.4l1-1")),
    WIFI_OFF(s("M2 2l20 20M8.5 16.4a5 5 0 0 1 7 0M5 12.9a10 10 0 0 1 3.2-2.1M10.7 5.1A15 15 0 0 1 22 9M2 9a15 15 0 0 1 4-2.7"), f("M10.8 20a1.2 1.2 0 1 0 2.4 0a1.2 1.2 0 1 0 -2.4 0Z")),
    BELL(s("M6 9a6 6 0 0 1 12 0c0 6 2.5 7.5 2.5 7.5h-17S6 15 6 9M10 20a2 2 0 0 0 4 0")),
    PLUS(s("M12 5v14M5 12h14")),
    DESKTOP(s("M4.5 4h15a2 2 0 0 1 2 2v8a2 2 0 0 1 -2 2h-15a2 2 0 0 1 -2 -2v-8a2 2 0 0 1 2 -2Z"), s("M8 20h8M12 16v4")),
    INFO(s("M3 12a9 9 0 1 0 18 0a9 9 0 1 0 -18 0Z"), s("M12 11v5.5"), f("M10.9 7.7a1.1 1.1 0 1 0 2.2 0a1.1 1.1 0 1 0 -2.2 0Z")),}

/** Icons only decorate: the control around them has the name. */
@Composable
fun Icon(icon: Icons, size: Int = 22, color: Color = colors.text, strokeWidth: Float = 1.8f) {
    Box(
        Modifier.size(size.dp).drawSmooth {
            scale(this.size.width / 24f, pivot = Offset.Zero) {
                for (part in icon.parts) {
                    if (part.filled) drawPath(part.path, color, style = Fill)
                    if (part.stroked) drawPath(part.path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        },
    )
}

/** Draws once into a picture, as the Expo app does with its icons: drawn straight to the screen, some devices leave the edges jagged. */
fun Modifier.drawSmooth(draw: DrawScope.() -> Unit): Modifier = drawWithCache {
    val picture = ImageBitmap(ceil(size.width).toInt().coerceAtLeast(1), ceil(size.height).toInt().coerceAtLeast(1))
    CanvasDrawScope().draw(this, layoutDirection, Canvas(picture), size, draw)
    onDrawBehind { drawImage(picture) }
}
