package com.fazli.vispar.core

import kotlin.math.max
import kotlin.math.min
import kotlinx.serialization.Serializable

enum class Shape { PHONE, TABLET, WIDE, TV }

/** The sizes of a window, in dp. The same numbers as `useLayout` in the Expo app. */
data class WindowLayout(
    val width: Int,
    val height: Int,
    val shape: Shape,
    val gutter: Int,
    val posterWidth: Int,
    /** Wide cards: continue watching. */
    val cardWidth: Int,
) {
    val isTv get() = shape == Shape.TV
    val isWide get() = shape == Shape.WIDE
}

internal fun round(x: Double): Int = Math.floor(x + 0.5).toInt()

fun windowLayout(width: Int, height: Int, tv: Boolean, density: String): WindowLayout {
    val shape = when {
        tv -> Shape.TV
        width >= 900 -> Shape.WIDE
        width >= 600 -> Shape.TABLET
        else -> Shape.PHONE
    }
    val scale = when (density) {
        "compact" -> 0.84
        "large" -> 1.2
        else -> 1.0
    }
    val w = width.toDouble()
    val gutter = when (shape) {
        Shape.TV -> 48
        Shape.WIDE -> round(min(64.0, max(20.0, w * 0.03)))
        Shape.TABLET -> 24
        Shape.PHONE -> 16
    }
    val poster = when (shape) {
        Shape.TV -> 150
        Shape.WIDE -> round(min(232.0, max(172.0, w / 11)))
        Shape.TABLET -> 140
        Shape.PHONE -> 118
    }
    val card = when (shape) {
        Shape.TV -> 300.0
        Shape.WIDE -> min(400.0, max(300.0, w / 6.4))
        Shape.TABLET -> 260.0
        Shape.PHONE -> 232.0
    }
    return WindowLayout(width, height, shape, gutter, round(poster * scale), round(card * scale))
}

const val SIDE_RAIL_WIDTH = 112

@Serializable
data class GridMetrics(val columns: Int, val cell: Int, val gap: Int)

/** Columns, card width and gap of the poster grid. Cards grow to fill the row, and there are never fewer than three. */
fun gridMetrics(l: WindowLayout): GridMetrics {
    val usable = l.width - (if (l.isTv) SIDE_RAIL_WIDTH else 0) - l.gutter * 2
    val gap = if (l.isTv) 22 else if (l.isWide) 18 else 10
    val minCell = if (l.isWide || l.isTv) l.posterWidth else round(l.posterWidth * 0.88)
    val columns = max(3, Math.floorDiv(usable + gap, minCell + gap))
    return GridMetrics(columns, Math.floorDiv(usable - gap * (columns - 1), columns), gap)
}

@Serializable
data class CellMetrics(val columns: Int, val cell: Int)

/** Columns and widths on the library page: posters, continue-watching cards and history rows. */
@Serializable
data class LibraryMetrics(val gap: Int, val posters: CellMetrics, val cards: CellMetrics, val history: CellMetrics)

fun libraryMetrics(l: WindowLayout): LibraryMetrics {
    val usable = l.width - (if (l.isTv) SIDE_RAIL_WIDTH else 0) - l.gutter * 2
    val gap = if (l.isTv) 22 else if (l.isWide) 18 else 10
    fun fit(least: Double) = Math.floor((usable + gap) / (least + gap)).toInt()
    fun cells(columns: Int) = CellMetrics(columns, Math.floorDiv(usable - gap * (columns - 1), columns))
    return LibraryMetrics(
        gap,
        cells(max(3, fit(if (l.isWide || l.isTv) l.posterWidth.toDouble() else l.posterWidth * 0.88))),
        cells(max(2, fit(l.cardWidth.toDouble()))),
        // Rows of about 400 dp on wide windows.
        cells(max(1, fit(400.0))),
    )
}

@Serializable
data class RailMetrics(val padV: Int, val logo: Int, val logoGap: Int, val item: Int, val gap: Int) {
    fun height(items: Int): Int = padV * 2 + logo + logoGap + items * item + max(0, items - 1) * gap
}

private val ROOMY = RailMetrics(28, 44, 28, 68, 10)

/** The TV side bar: the roomy one where it fits, else items sized to the space that is left. */
fun railMetrics(height: Int, items: Int): RailMetrics {
    if (ROOMY.height(items) <= height) return ROOMY
    val compact = RailMetrics(16, 36, 10, 0, 6)
    val free = height - compact.height(items)
    return compact.copy(item = max(40, min(ROOMY.item, Math.floorDiv(free, max(1, items)))))
}

/** Leaves room for the first row to peek in below the slider. */
fun tvHeroHeight(height: Int): Int = min(470, round(height * 0.66))

fun tvHeroTitleSize(height: Int): Int = if (height < 640) 40 else 56

fun heroHeight(layout: WindowLayout): Double = when {
    layout.isTv -> tvHeroHeight(layout.height).toDouble()
    layout.isWide -> min(max(620.0, layout.height * 0.56), max(460.0, layout.width * 0.38))
    else -> min(if (layout.width >= 600) 440 else 400, max(300, round(layout.height * 0.82))).toDouble()
}
