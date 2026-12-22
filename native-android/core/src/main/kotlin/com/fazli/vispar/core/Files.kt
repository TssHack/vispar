package com.fazli.vispar.core

/** What kind of file a source is, how good it is, and which one to play. */

private val DIGITS3 = Regex("[0-9]{3,4}")
private val FOUR_K = Regex("4k", RegexOption.IGNORE_CASE)
private val TRAILER = Regex("تیزر|trailer|teaser", RegexOption.IGNORE_CASE)
private val TRAILER_URL = Regex("/tizer/|trailer|teaser", RegexOption.IGNORE_CASE)
private val M3U8_TYPE = Regex("m3u8", RegexOption.IGNORE_CASE)
private val M3U8_URL = Regex("\\.m3u8(\\?|$)", RegexOption.IGNORE_CASE)
private val EXTENSION = Regex("[a-z0-9]{1,5}")
private val KNOWN = setOf("mkv", "mp4", "webm", "m3u8", "avi", "wmv", "flv", "mov")

/** Sort key, so that higher resolutions come first. */
fun qualityRank(quality: String): Int = DIGITS3.find(quality)?.value?.toInt() ?: if (FOUR_K.containsMatchIn(quality)) 2160 else 0

/** Teasers and trailers are short clips, never a stand-in for the film. */
fun isTrailer(source: Source): Boolean = TRAILER.containsMatchIn(source.quality) || TRAILER_URL.containsMatchIn(source.url)

/** HLS streams can be played, but not saved as a single file. */
fun isStreamOnly(source: Source): Boolean = M3U8_TYPE.containsMatchIn(source.type) || M3U8_URL.containsMatchIn(source.url)

/** `decodeURIComponent`, or null for text it rejects. */
internal fun decodeUri(text: String): String? {
    if ('%' !in text) return text
    val bytes = java.io.ByteArrayOutputStream()
    var i = 0
    while (i < text.length) {
        if (text[i] == '%') {
            val byte = text.substring(minOf(i + 1, text.length), minOf(i + 3, text.length)).takeIf { it.length == 2 }?.toIntOrNull(16) ?: return null
            bytes.write(byte)
            i += 3
        } else {
            val end = if (text[i].isHighSurrogate() && i + 1 < text.length) i + 2 else i + 1
            bytes.write(text.substring(i, end).toByteArray(Charsets.UTF_8))
            i = end
        }
    }
    return runCatching {
        Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
    }.getOrNull()
}

private fun extensionOf(url: String): String {
    val raw = url.substringBefore('?').substringBefore('#')
    val path = decodeUri(raw) ?: raw
    val dot = path.lastIndexOf('.')
    return if (dot <= path.lastIndexOf('/')) "" else path.substring(dot + 1).lower()
}

/**
 * The container of a source, or null when nothing says. The extension of the address is what the file
 * really is, so it wins; the catalogue's type is for addresses without one.
 */
fun containerOf(source: Source): String? {
    val ext = extensionOf(source.url)
    if (ext in KNOWN) return ext
    val type = source.type.lower().jsTrim()
    if (type in KNOWN) return type
    if ("m3u8" in type) return "m3u8"
    return if (EXTENSION.matches(ext)) "other" else null
}

/** Highest resolution first; at the same one, files before streams. */
fun sortSources(sources: List<Source>): List<Source> = sources.sortedWith(compareByDescending<Source> { qualityRank(it.quality) }.thenBy { isStreamOnly(it) })

/**
 * The file for the viewer's usual quality: that resolution, else the closest one below it, else the
 * lowest. `like` is the label of a file picked by hand, such as "720 زیرنویس": the same label wins, then
 * its resolution takes the place of `preferred`. Trailers count only when there is nothing else.
 */
fun pickSource(sources: List<Source>, preferred: String = "best", like: String? = null): Source? {
    val full = sources.filterNot(::isTrailer)
    val sorted = sortSources(full.ifEmpty { sources })
    if (sorted.isEmpty()) return null
    if (!like.isNullOrEmpty()) sorted.find { it.quality == like }?.let { return it }
    val liked = qualityRank(like.orEmpty())
    if (liked == 0 && preferred == "best") return sorted.first()
    val target = if (liked > 0) liked else preferred.toInt()
    return sorted.find { qualityRank(it.quality) in 1..target } ?: sorted.last()
}
