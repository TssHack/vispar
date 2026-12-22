package com.fazli.vispar.core

import java.util.Locale

/*
 * What JavaScript means by white space, digits and numbers. The rules of the Expo app are ported from
 * there, and Android's own regular expressions follow Unicode: `\d` would also take Persian digits and
 * `\s` a different set of spaces. Patterns therefore spell out their characters.
 */

/** JavaScript's `\s`, for use inside a character class. */
internal const val WS = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

internal fun Char.isJsSpace(): Boolean = when (this) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF' -> true
    else -> this in '\u2000'..'\u200A'
}

internal fun String.jsTrim(): String = trim { it.isJsSpace() }

internal fun String.lower(): String = lowercase(Locale.ROOT)

/** `String(n)`: whole numbers carry no decimal part. */
internal fun jsNumber(n: Double): String = if (n == Math.rint(n) && Math.abs(n) < 1e15) n.toLong().toString() else n.toString()

private val DECIMAL = Regex("[+-]?([0-9]+\\.?[0-9]*|\\.[0-9]+)([eE][+-]?[0-9]+)?")
private val HEX = Regex("0[xX][0-9a-fA-F]{1,12}")

/** `Number(text)` for text that is not blank, or null where JavaScript answers NaN or infinity. */
internal fun jsToNumber(text: String): Double? {
    val t = text.jsTrim()
    if (HEX.matches(t)) return t.substring(2).toLong(16).toDouble()
    return if (DECIMAL.matches(t)) t.toDouble().takeIf { it.isFinite() } else null
}
