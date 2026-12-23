package com.fazli.vispar.core

import java.io.IOException
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

/*
 * Reads the subtitle inside a Matroska file with small requests, while the film plays. The start of the
 * file says where the tracks and the index are, and the index has the time and place of every line.
 */

/** The bytes from `first` to `last`, both included. Fails when the server would send the whole file. */
typealias ReadRange = suspend (first: Long, last: Long) -> ByteArray

@Serializable
data class MkvTrack(
    val number: Int,
    /** srt or ass */
    val format: String,
    val language: String,
    val name: String? = null,
    val isDefault: Boolean,
    val isForced: Boolean,
)

@Serializable
data class MkvPoint(val time: Long, val cluster: Long, val relative: Long, val duration: Long? = null)

@Serializable
data class MkvIndex(
    /** Where the positions of the file are counted from. */
    val segmentStart: Long,
    /** Nanoseconds in one unit of time. */
    val timescale: Long,
    val tracks: List<MkvTrack>,
    /** The lines of each track, by time. */
    val cues: Map<Int, List<MkvPoint>>,
)

@Serializable
enum class MkvProblem(val key: String) { NOT_MKV("not-mkv"), NO_TEXT_TRACK("no-text-track"), NO_INDEX("no-index") }

/** The file has no subtitle that can be read here. */
class MkvUnusable(val problem: MkvProblem) : Exception(problem.key)

/** A server that ignores ranges. Asking again does not help. */
class RangeRefused(status: Int) : IOException("range not supported ($status)")

/** The numbers of the elements, as in the Matroska specification. */
private object El {
    const val EBML = 0x1A45DFA3L
    const val SEGMENT = 0x18538067L
    const val SEEK_HEAD = 0x114D9B74L
    const val SEEK = 0x4DBBL
    const val SEEK_ID = 0x53ABL
    const val SEEK_POSITION = 0x53ACL
    const val INFO = 0x1549A966L
    const val TIMESTAMP_SCALE = 0x2AD7B1L
    const val TRACKS = 0x1654AE6BL
    const val TRACK_ENTRY = 0xAEL
    const val TRACK_NUMBER = 0xD7L
    const val TRACK_TYPE = 0x83L
    const val CODEC_ID = 0x86L
    const val LANGUAGE = 0x22B59CL
    const val LANGUAGE_BCP47 = 0x22B59DL
    const val NAME = 0x536EL
    const val FLAG_DEFAULT = 0x88L
    const val FLAG_FORCED = 0x55AAL
    const val CONTENT_ENCODINGS = 0x6D80L
    const val CUES = 0x1C53BB6BL
    const val CUE_POINT = 0xBBL
    const val CUE_TIME = 0xB3L
    const val CUE_TRACK_POSITIONS = 0xB7L
    const val CUE_TRACK = 0xF7L
    const val CUE_CLUSTER_POSITION = 0xF1L
    const val CUE_RELATIVE_POSITION = 0xF0L
    const val CUE_DURATION = 0xB2L
    const val CLUSTER = 0x1F43B675L
    const val SIMPLE_BLOCK = 0xA3L
    const val BLOCK_GROUP = 0xA0L
    const val BLOCK = 0xA1L
    const val BLOCK_DURATION = 0x9BL
}

private const val HEAD_BYTES = 128 * 1024
private const val BLOCK_BYTES = 4096
private const val MAX_INDEX_BYTES = 4 * 1024 * 1024
private const val TEXT_TRACK = 0x11L

/** A size that the file leaves open. */
internal const val UNKNOWN_SIZE = Long.MAX_VALUE

internal class Vint(val value: Long, val length: Int)

/** A number whose first byte says how long it is. `id`: element numbers keep that mark. */
internal fun readVint(buf: ByteArray, at: Int, id: Boolean = false): Vint? {
    val first = buf.getOrNull(at)?.toInt()?.and(0xFF) ?: return null
    if (first == 0) return null
    val length = Integer.numberOfLeadingZeros(first) - 23
    if (at + length > buf.size) return null
    val rest = (0x80 shr (length - 1)) - 1
    var value = (if (id) first else first and rest).toLong()
    var allOnes = first and rest == rest
    for (k in 1 until length) {
        val b = buf[at + k].toInt() and 0xFF
        if (b != 0xFF) allOnes = false
        value = value * 256 + b
    }
    return Vint(if (!id && allOnes) UNKNOWN_SIZE else value, length)
}

/** The content lies from `data` to `end`, which may be past what was read. */
private class Element(val id: Long, val data: Int, val end: Long)

/** The elements inside of a range, up to the first one that is cut off. */
private fun ByteArray.children(start: Int, end: Long): Sequence<Element> = sequence {
    var at = start.toLong()
    val limit = min(end, size.toLong())
    while (at < limit) {
        val id = readVint(this@children, at.toInt(), id = true) ?: return@sequence
        val length = readVint(this@children, at.toInt() + id.length) ?: return@sequence
        val data = at.toInt() + id.length + length.length
        val stop = if (length.value == UNKNOWN_SIZE) limit else data + length.value
        yield(Element(id.value, data, stop))
        if (stop <= at) return@sequence
        at = stop
    }
}

private fun ByteArray.children(of: Element) = children(of.data, of.end)
private fun ByteArray.content(of: Element): ByteArray = copyOfRange(min(of.data, size), min(of.end, size.toLong()).toInt().coerceAtLeast(min(of.data, size)))
private fun ByteArray.number(of: Element): Long = content(of).fold(0L) { n, b -> n * 256 + (b.toInt() and 0xFF) }
private fun ByteArray.word(of: Element): String = String(content(of).filter { it != 0.toByte() }.toByteArray(), Charsets.ISO_8859_1)

private fun formatOf(codec: String): String? = when (codec) {
    "S_TEXT/UTF8", "S_TEXT/ASCII", "S_TEXT/WEBVTT" -> "srt"
    "S_TEXT/ASS", "S_TEXT/SSA", "S_ASS", "S_SSA" -> "ass"
    // The others are pictures.
    else -> null
}

private fun textTracks(buf: ByteArray, tracks: Element): List<MkvTrack> = buf.children(tracks).filter { it.id == El.TRACK_ENTRY }.mapNotNull { entry ->
    var number = 0L
    var type = 0L
    var codec = ""
    var language = "eng"
    var tag = ""
    var name: String? = null
    var isDefault = true
    var isForced = false
    var packed = false
    for (f in buf.children(entry)) when (f.id) {
        El.TRACK_NUMBER -> number = buf.number(f)
        El.TRACK_TYPE -> type = buf.number(f)
        El.CODEC_ID -> codec = buf.word(f)
        El.LANGUAGE -> language = buf.word(f).ifEmpty { language }
        El.LANGUAGE_BCP47 -> tag = buf.word(f)
        El.NAME -> name = decodeSubtitle(buf.content(f)).jsTrim().ifEmpty { null }
        El.FLAG_DEFAULT -> isDefault = buf.number(f) != 0L
        El.FLAG_FORCED -> isForced = buf.number(f) != 0L
        El.CONTENT_ENCODINGS -> packed = true
    }
    val format = formatOf(codec)
    if (type == TEXT_TRACK && number > 0 && format != null && !packed) MkvTrack(number.toInt(), format, tag.ifEmpty { language }, name, isDefault, isForced) else null
}.toList()

private fun cuePoints(buf: ByteArray, start: Int, wanted: Set<Int>): Map<Int, List<MkvPoint>> {
    val out = sortedMapOf<Int, MutableList<MkvPoint>>()
    for (point in buf.children(start, buf.size.toLong())) {
        if (point.id != El.CUE_POINT) continue
        var time = -1L
        val positions = mutableListOf<Element>()
        for (f in buf.children(point)) when (f.id) {
            El.CUE_TIME -> time = buf.number(f)
            El.CUE_TRACK_POSITIONS -> positions += f
        }
        if (time < 0) continue
        for (position in positions) {
            var track = 0L
            var cluster = -1L
            var relative = -1L
            var duration: Long? = null
            for (f in buf.children(position)) when (f.id) {
                El.CUE_TRACK -> track = buf.number(f)
                El.CUE_CLUSTER_POSITION -> cluster = buf.number(f)
                El.CUE_RELATIVE_POSITION -> relative = buf.number(f)
                El.CUE_DURATION -> duration = buf.number(f)
            }
            // Without its place in the cluster a line could be anywhere in megabytes of film.
            if (track.toInt() in wanted && cluster >= 0 && relative >= 0) out.getOrPut(track.toInt()) { mutableListOf() } += MkvPoint(time, cluster, relative, duration)
        }
    }
    return out.mapValues { (_, list) -> list.sortedBy { it.time } }
}

/** The text tracks of a file that its index knows. Fails with [MkvUnusable] when there is none. */
suspend fun readMkvIndex(read: ReadRange): MkvIndex {
    fun unusable(problem: MkvProblem): Nothing = throw MkvUnusable(problem)

    val head = read(0, HEAD_BYTES - 1L)
    if (readVint(head, 0, id = true)?.value != El.EBML) unusable(MkvProblem.NOT_MKV)
    val segment = head.children(0, head.size.toLong()).find { it.id == El.SEGMENT } ?: unusable(MkvProblem.NOT_MKV)

    val places = mutableMapOf<Long, Long>()
    var info: Element? = null
    var tracks: Pair<ByteArray, Element>? = null
    for (el in head.children(segment.data, head.size.toLong())) {
        when {
            el.id == El.SEEK_HEAD -> for (seek in head.children(el)) {
                if (seek.id != El.SEEK) continue
                var id = 0L
                var position = -1L
                for (f in head.children(seek)) when (f.id) {
                    El.SEEK_ID -> id = head.number(f)
                    El.SEEK_POSITION -> position = head.number(f)
                }
                if (id != 0L && position >= 0) places.putIfAbsent(id, position)
            }
            el.id == El.INFO && el.end <= head.size -> info = el
            el.id == El.TRACKS && el.end <= head.size -> tracks = head to el
        }
        if (el.id == El.CLUSTER) break
    }
    val timescale = info?.let { i -> head.children(i).filter { it.id == El.TIMESTAMP_SCALE }.map { head.number(it) }.lastOrNull { it > 0 } } ?: 1_000_000L

    /** An element that lies further on in the file, and where its content starts. */
    suspend fun fetch(id: Long): Pair<ByteArray, Int>? {
        val at = segment.data + (places[id] ?: return null)
        val start = read(at, at + 15)
        val found = readVint(start, 0, id = true)?.takeIf { it.value == id } ?: return null
        val length = readVint(start, found.length)?.takeIf { it.value <= MAX_INDEX_BYTES } ?: return null
        val data = found.length + length.length
        return read(at, at + data + length.value - 1) to data
    }

    val (buf, el) = tracks ?: fetch(El.TRACKS)?.let { (bytes, data) -> bytes to Element(El.TRACKS, data, bytes.size.toLong()) } ?: unusable(MkvProblem.NOT_MKV)
    val text = textTracks(buf, el)
    if (text.isEmpty()) unusable(MkvProblem.NO_TEXT_TRACK)

    val (index, data) = fetch(El.CUES) ?: unusable(MkvProblem.NO_INDEX)
    val cues = cuePoints(index, data, text.map { it.number }.toSet())
    val indexed = text.filter { !cues[it.number].isNullOrEmpty() }
    if (indexed.isEmpty()) unusable(MkvProblem.NO_INDEX)
    return MkvIndex(segment.data.toLong(), timescale, indexed, cues)
}

internal class MkvBlock(val payload: ByteArray, val duration: Long?)

/** The block of `track` at the start of `buf`, or up to 7 bytes in: that depends on how the size of the cluster was written. */
internal fun mkvBlock(buf: ByteArray, track: Int): MkvBlock? {
    for (skip in 0..7) {
        val id = readVint(buf, skip, id = true) ?: continue
        if (id.value != El.SIMPLE_BLOCK && id.value != El.BLOCK_GROUP) continue
        val length = readVint(buf, skip + id.length) ?: continue
        if (length.value > BLOCK_BYTES * 4) continue
        val data = skip + id.length + length.length
        var block = Element(id.value, data, data + length.value)
        var duration: Long? = null
        if (id.value == El.BLOCK_GROUP) {
            var inner: Element? = null
            for (f in buf.children(block)) when (f.id) {
                El.BLOCK -> inner = f
                El.BLOCK_DURATION -> duration = buf.number(f)
            }
            block = inner ?: continue
        }
        val number = readVint(buf, block.data)?.takeIf { it.value == track.toLong() } ?: continue
        // Several frames in one block: never used for text.
        val flags = buf.getOrNull(block.data + number.length + 2) ?: continue
        if (flags.toInt() and 0x06 != 0) continue
        val start = block.data + number.length + 3
        if (block.end > buf.size || start > block.end) continue
        return MkvBlock(buf.copyOfRange(start, block.end.toInt()), duration)
    }
    return null
}

private const val GUESSED_SECONDS = 4.0
private const val REPORT_EVERY = 20

/**
 * Every line of one track, those at `from` seconds first. `onProgress` gets what has been read so far.
 * A line that cannot be read is tried once more at the end and then left out.
 *
 * Runs on one thread at a time: call it on a dispatcher that keeps to that.
 */
suspend fun readMkvTrack(read: ReadRange, index: MkvIndex, track: MkvTrack, from: Double = 0.0, atOnce: Int = 2, onProgress: (List<Cue>) -> Unit = {}): List<Cue> {
    val points = index.cues[track.number].orEmpty()
    fun seconds(units: Long) = units * index.timescale.toDouble() / 1e9
    val ahead = points.indexOfFirst { seconds(it.time) >= from - 2 }
    val order = if (ahead <= 0) points else points.drop(ahead) + points.take(ahead).asReversed()

    val cues = mutableListOf<Cue>()
    /** Those that the file gives no length. Two lines can be equal, so not by their value. */
    val guessed = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Cue, Boolean>())
    var reported = 0

    suspend fun readPoint(point: MkvPoint) {
        val at = index.segmentStart + point.cluster + 5 + point.relative
        val block = mkvBlock(read(at, at + 7 + BLOCK_BYTES - 1), track.number) ?: return
        val lines = linesFromText(decodeSubtitle(block.payload), ass = track.format == "ass")
        if (lines.isEmpty()) return
        val start = seconds(point.time)
        val length = (point.duration ?: block.duration)?.takeIf { it > 0 }
        val cue = Cue(start, start + (length?.let(::seconds) ?: GUESSED_SECONDS), lines)
        if (length == null) guessed += cue
        cues += cue
        if (cues.size - reported >= REPORT_EVERY) {
            reported = cues.size
            onProgress(cues.sortedBy { it.start })
        }
    }

    val failed = mutableListOf<MkvPoint>()
    suspend fun tryPoint(point: MkvPoint, onFailure: () -> Unit) = try {
        readPoint(point)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        onFailure()
    }
    // The film comes from the same server: more requests at once would take its share of the line.
    val waiting = order.iterator()
    coroutineScope {
        List(atOnce.coerceIn(1, 4)) {
            launch {
                while (waiting.hasNext()) {
                    val point = waiting.next()
                    tryPoint(point) { failed += point }
                }
            }
        }.joinAll()
    }
    for (point in failed.sortedBy { it.time }) tryPoint(point) {}

    val sorted = cues.sortedBy { it.start }
    val all = sorted.mapIndexed { i, cue ->
        val next = sorted.getOrNull(i + 1)
        if (cue in guessed && next != null && cue.end > next.start) cue.copy(end = next.start) else cue
    }
    onProgress(all)
    return all
}

/** Asks again after a failure, with a longer pause each time. */
fun retrying(read: ReadRange, attempts: Int = 3, pauseMs: Long = 1500): ReadRange = retry@{ first, last ->
    for (n in 1 until attempts) {
        try {
            return@retry read(first, last)
        } catch (e: IOException) {
            if (e is RangeRefused) throw e
            delay(pauseMs * n)
        }
    }
    read(first, last)
}
