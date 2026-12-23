package com.fazli.vispar.core

import kotlinx.serialization.Serializable

/** Text from subtitle bytes, and the lines with their times from that text. */

/** Windows-1256 from 0x80 on. Below that it is ASCII. */
private const val CP1256_HIGH =
    "€پ‚ƒ„…†‡ˆ‰ٹ‹Œچژڈ" + // 80-8F
        "گ‘’“”•–—ک™ڑ›œ\u200C\u200Dں" + // 90-9F
        "\u00A0،¢£¤¥¦§¨©ھ«¬\u00AD®¯" + // A0-AF
        "°±²³´µ¶·¸¹؛»¼½¾؟" + // B0-BF
        "ہءآأؤإئابةتثجحخد" + // C0-CF
        "ذرزسشصض×طظعغـفقك" + // D0-DF
        "àلâمنهوçèéêëىيîï" + // E0-EF
        "\u064B\u064C\u064D\u064Eô\u064F\u0650÷\u0651ù\u0652ûü\u200E\u200Fے" // F0-FF

/** A Persian text in Windows-1256 almost never is. */
internal fun isUtf8(bytes: ByteArray): Boolean {
    var i = 0
    while (i < bytes.size) {
        val extra = when (bytes[i].toInt() and 0xFF) {
            in 0..0x7F -> 0
            in 0xC2..0xDF -> 1
            in 0xE0..0xEF -> 2
            in 0xF0..0xF4 -> 3
            else -> return false
        }
        for (k in 1..extra) if (i + k >= bytes.size || (bytes[i + k].toInt() and 0xC0) != 0x80) return false
        i += extra + 1
    }
    return true
}

private fun utf16(bytes: ByteArray, little: Boolean): String = buildString(bytes.size / 2) {
    for (i in 2 until bytes.size - 1 step 2) {
        val a = bytes[i].toInt() and 0xFF
        val b = bytes[i + 1].toInt() and 0xFF
        append((if (little) a or (b shl 8) else (a shl 8) or b).toChar())
    }
}

/** UTF-16 with its mark, UTF-8, or else Windows-1256, which many Persian files still use. */
fun decodeSubtitle(bytes: ByteArray): String {
    fun starts(a: Int, b: Int) = bytes.size >= 2 && bytes[0] == a.toByte() && bytes[1] == b.toByte()
    return when {
        starts(0xFF, 0xFE) -> utf16(bytes, little = true)
        starts(0xFE, 0xFF) -> utf16(bytes, little = false)
        isUtf8(bytes) -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
        // The code page has the Arabic letters where the app shows the Persian ones.
        else -> bytes.map { b -> (b.toInt() and 0xFF).let { if (it < 0x80) it.toChar() else CP1256_HIGH[it - 0x80] } }.joinToString("").replace('ي', 'ی').replace('ك', 'ک')
    }
}

/** Times in seconds. The end is the first moment without it. */
@Serializable
data class Cue(val start: Double, val end: Double, val lines: List<String>)

/** `00:01:02,500`, `0:01:02.5` and `01:02.500`: the hour may be missing. */
private const val CLOCK = "(?:([0-9]{1,3}):)?([0-9]{1,2}):([0-9]{2})[.,]([0-9]{1,3})"
private val TIMING = Regex("^[$WS]*$CLOCK[$WS]*-->[$WS]*$CLOCK")

private val OVERRIDES = Regex("\\{\\\\[^}]*\\}")
private val TAGS = Regex("</?[a-zA-Z][^>]*>")
private val DIRECTION = Regex("[\\u200E\\u200F\\u202A-\\u202E]")
private val DIALOGUE = Regex("^Dialogue:[$WS]*", RegexOption.IGNORE_CASE)

private fun seconds(parts: List<String>): Double {
    val (h, m, s, ms) = parts
    // ".5" is 500 ms and ".05" is 50.
    return (h.toIntOrNull() ?: 0) * 3600 + m.toInt() * 60 + s.toInt() + ms.padEnd(3, '0').toInt() / 1000.0
}

/** Styles are not drawn, so their marks go. */
private fun cleanLine(raw: String): String = raw.replace(OVERRIDES, "").replace(TAGS, "").replace(DIRECTION, "").jsTrim()

private fun plainLines(text: String): List<String> = text.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n')

/** One event of a subtitle track. `ass`: only the last of its fields is text, and `\N` breaks the line there. */
fun linesFromText(text: String, ass: Boolean = false): List<String> {
    var body = plainLines(text).joinToString("\n")
    if (ass) {
        val dialogue = DIALOGUE.containsMatchIn(body)
        val fields = body.replaceFirst(DIALOGUE, "").split(',')
        // A line of a file starts with the layer and two times, a block of Matroska with its number.
        val skip = if (dialogue) 9 else 8
        body = (if (fields.size > skip) fields.drop(skip).joinToString(",") else body).replace("\\N", "\n").replace("\\n", "\n")
    }
    return body.split('\n').map(::cleanLine).filter { it.isNotEmpty() }
}

/** SubRip or WebVTT, sorted and without repeats. A broken block costs that block, not the file. */
fun parseSubtitles(input: String): List<Cue> {
    val lines = plainLines(input)
    val cues = mutableListOf<Cue>()
    var i = 0
    while (i < lines.size) {
        val timing = TIMING.find(lines[i++])?.groupValues ?: continue
        val start = seconds(timing.subList(1, 5))
        val end = seconds(timing.subList(5, 9))
        val body = mutableListOf<String>()
        while (i < lines.size && lines[i].jsTrim().isNotEmpty() && !TIMING.containsMatchIn(lines[i])) cleanLine(lines[i++]).takeIf { it.isNotEmpty() }?.let(body::add)
        if (body.isNotEmpty() && end > start) cues += Cue(start, end, body)
    }
    val sorted = cues.sortedWith(compareBy<Cue>({ it.start }, { it.end }))
    return sorted.filterIndexed { n, cue -> n == 0 || sorted[n - 1] != cue }
}

/** The lines of a film, sorted by their start. */
class Cues(val list: List<Cue>) {
    /** How far back a line that is still showing can have started. */
    private val longest: Double = list.maxOfOrNull { it.end - it.start } ?: 0.0

    fun isEmpty() = list.isEmpty()

    /** The last one that has started, or -1. */
    private fun lastStarted(time: Double): Int {
        var low = 0
        var high = list.size - 1
        while (low <= high) {
            val mid = (low + high) / 2
            if (list[mid].start <= time) low = mid + 1 else high = mid - 1
        }
        return high
    }

    private inline fun showing(time: Double, each: (Cue) -> Unit) {
        var i = lastStarted(time)
        while (i >= 0 && list[i].start >= time - longest) {
            if (time < list[i].end) each(list[i])
            i--
        }
    }

    /** All that show now, earliest first: in a fast talk the next line starts before the last one ends. */
    fun at(time: Double): List<Cue> = buildList { showing(time) { add(it) } }.asReversed().toList()

    /** When a line comes or goes next, or null when nothing changes any more. */
    fun nextChange(time: Double): Double? {
        var next = list.getOrNull(lastStarted(time) + 1)?.start ?: Double.POSITIVE_INFINITY
        showing(time) { next = minOf(next, it.end) }
        return next.takeIf { it.isFinite() }
    }

    companion object {
        val NONE = Cues(emptyList())
    }
}
