package com.fazli.vispar.core

import kotlinx.serialization.Serializable

/**
 * The catalogue's description is an information card: `key: value` lines, then "خلاصه داستان:" and the
 * story, often with a note about subtitles at the end. This takes them apart.
 */
@Serializable
data class ParsedDescription(val synopsis: String = "", val fields: Map<String, String> = emptyMap(), val note: String = "")

private val FIELD_KEYS = mapOf(
    "نام اصلی" to "originalTitle",
    "نام فیلم" to "persianTitle",
    "نام پارسی" to "persianTitle",
    "سایر عناوین" to "otherTitles",
    "ژانر" to "genres",
    "محصول کشور" to "country",
    "کشور" to "country",
    "زبان" to "language",
    "رده سنی" to "ageRating",
    "کارگردان" to "director",
    "ستارگان" to "cast",
    "پخش از شبکه" to "network",
    "تعداد قسمت ها" to "episodes",
    "تعداد قسمت‌ها" to "episodes",
    "سال انتشار" to "year",
    "تاریخ انتشار" to "year",
    "فرمت" to "format",
    "کیفیت" to "quality",
    "حجم" to "size",
    "امتیاز فیلم" to "rating",
    "امتیاز سریال" to "rating",
    "وضعیت" to "status",
    "روز های پخش" to "airing",
)

private const val ANY = "[^\\n\\r\\u2028\\u2029]"
private val MARKER = Regex("خلاصه[$WS\\u200c]*(?:ی[$WS\\u200c]*)?(?:داستان|سریال|فیلم)[$WS]*[:：]?")
private val FIELD_LINE = Regex("^[$WS]*([^\\n:：]{2,32}?)[$WS]*[:：][$WS]*($ANY*?)[$WS]*$")
private val NOTE = Regex("زیرنویس$ANY{0,12}چسبیده|چسبیده$ANY{0,12}زیرنویس|دوبله|hardsub", RegexOption.IGNORE_CASE)
private val MARKS = Regex("[\\u200c\\u200e\\u200f]")
private val SERIES_WORD = Regex("[$WS]*سریال[$WS]*")
private val SPACE_RUN = Regex("[$WS]+")
private val LINE_END = Regex("\\r\\n?")
private val BLANK_LINES = Regex("\\n{3,}")

private fun fieldOf(line: String): Pair<String, String>? {
    val (name, value) = FIELD_LINE.find(line)?.destructured ?: return null
    val key = FIELD_KEYS[name.replace(MARKS, " ").replace(SERIES_WORD, " ").replace(SPACE_RUN, " ").jsTrim()] ?: return null
    return key to value.jsTrim()
}

private fun clean(s: String) = s.replace(LINE_END, "\n").replace(BLANK_LINES, "\n\n").jsTrim()

fun parseDescription(raw: String): ParsedDescription {
    val text = clean(raw)
    if (text.isEmpty()) return ParsedDescription()
    val marker = MARKER.find(text)
    val head = if (marker == null) text else text.substring(0, marker.range.first)
    val fields = LinkedHashMap<String, String>()
    val found = head.split('\n').mapNotNull(::fieldOf)
    found.forEach { (key, value) -> if (value.isNotEmpty()) fields.putIfAbsent(key, value) }
    // An ordinary description, even one with a colon in it, is shown as it is.
    if (marker == null && found.size < 3) return ParsedDescription(synopsis = text)

    val lines = clean(if (marker == null) "" else text.substring(marker.range.last + 1)).split('\n').toMutableList()
    var note = ""
    // After the story come blank lines, notes about the file, and more fields.
    while (lines.isNotEmpty()) {
        val line = lines.last()
        val field = fieldOf(line)
        when {
            line.jsTrim().isEmpty() -> Unit
            NOTE.containsMatchIn(line) -> note = if (note.isEmpty()) line.jsTrim() else "${line.jsTrim()}، $note"
            field != null -> if (field.second.isNotEmpty()) fields.putIfAbsent(field.first, field.second)
            else -> break
        }
        lines.removeAt(lines.lastIndex)
    }
    return ParsedDescription(lines.joinToString("\n").jsTrim(), fields, note)
}
