package com.fazli.vispar.core

import kotlinx.serialization.Serializable

/** Which subtitle a file gets. */

private val HARD_SUB = Regex("hardsub", RegexOption.IGNORE_CASE)

/** The words are part of the picture, and any other subtitle would lie over them. */
fun hasBurntSubtitle(source: Source): Boolean = HARD_SUB.containsMatchIn("${source.quality} ${source.url}")

@Serializable
data class SubtitleTrack(
    val id: String,
    val language: String = "",
    val label: String = "",
    /** As the file has it. */
    val name: String? = null,
    val isDefault: Boolean = false,
) {
    /** For the menu. */
    val title: String get() = (name?.jsTrim().orEmpty().ifEmpty { label }.ifEmpty { language }).jsTrim()
}

private const val WORD_END = "(?![A-Za-z0-9_])"
private val PERSIAN = Regex("^(fa|per|fas)$WORD_END|farsi|persian|فارسی|پارسی", RegexOption.IGNORE_CASE)
private val ENGLISH = Regex("^(en|eng)$WORD_END|english|انگلیسی", RegexOption.IGNORE_CASE)

/** Files often name the language only in the title of the track. */
private fun SubtitleTrack.speaks(language: Regex) = listOf(this.language, name.orEmpty(), label).any { language.containsMatchIn(it.jsTrim()) }

val SubtitleTrack.isPersian: Boolean get() = speaks(PERSIAN)

/** The track to begin with: the language chosen for this title, then the preferred one, then the default of the file. */
fun pickTrack(tracks: List<SubtitleTrack>, preference: String, saved: String? = null): SubtitleTrack? {
    if (!saved.isNullOrEmpty()) {
        // The file may say "eng" where the decoder says "en".
        val code = languageCode(saved)
        (tracks.find { it.language == saved } ?: tracks.find { code.isNotEmpty() && languageCode(it.language) == code })?.let { return it }
    }
    if (preference != "auto") {
        val wanted = tracks.filter { it.speaks(if (preference == "fa") PERSIAN else ENGLISH) }
        (wanted.find { it.isDefault } ?: wanted.firstOrNull())?.let { return it }
    }
    return tracks.find { it.isDefault } ?: tracks.firstOrNull()
}

private val SPACES = Regex("[$WS]+")
private val LINK = Regex("^https?://[^$WS/]+\\.[^$WS/]+", RegexOption.IGNORE_CASE)

/** The link in a text that was pasted, or null. Any address may be a subtitle: what it holds decides. */
fun subtitleLink(text: String): String? = text.jsTrim().split(SPACES).first().takeIf { LINK.containsMatchIn(it) }

/** A link that failed stays saved for next time, but is not used again in this one. */
fun SubtitleChoice.withoutDeadLink(dead: String?): SubtitleChoice = if (!dead.isNullOrEmpty() && url == dead) copy(url = null) else this

@Serializable
enum class SidecarStep { NONE, DISABLED, LOAD_SAVED, PROBE }

/** What to do about a subtitle file of its own. `known`: the tracks inside the film have been read. */
fun planSidecar(source: Source?, enabled: Boolean, autoProbe: Boolean, hasTracks: Boolean, known: Boolean, saved: SubtitleChoice, probedFor: String?): SidecarStep = when {
    source == null || source.url.isEmpty() || !enabled -> SidecarStep.NONE
    hasBurntSubtitle(source) -> SidecarStep.DISABLED
    saved.off == true -> SidecarStep.DISABLED
    !saved.url.isNullOrEmpty() -> SidecarStep.LOAD_SAVED
    // Guessing at names is only for a film that has nothing of its own.
    !autoProbe || probedFor == source.url || !known || hasTracks -> SidecarStep.NONE
    else -> SidecarStep.PROBE
}

private val ENDING = Regex("[a-z0-9]{1,5}", RegexOption.IGNORE_CASE)
private val QUERY = Regex("[?#]")

/** Where a subtitle usually lies beside a film, the likeliest first. */
fun sidecarNames(video: String): List<String> {
    val path = video.split(QUERY, 2).first()
    val dot = path.lastIndexOf('.')
    val named = dot > path.lastIndexOf('/') && dot > 0 && ENDING.matches(path.substring(dot + 1))
    val base = if (named) path.substring(0, dot) else path
    return listOf(".fa.srt", ".srt", ".persian.srt", ".fa.vtt", ".vtt").map { base + it }
}

/** An episode has a subtitle of its own. */
fun subtitleKey(type: ContentType?, id: Long, episodeId: Long? = null): String? = if (type == null || id == 0L) null else progressKey(type, id, episodeId)

const val MAX_SUBTITLE_SHIFT = 30_000

/** The nearest quarter of a second, half a minute at most. */
fun subtitleShift(ms: Int): Int = (round(ms / 250.0) * 250).coerceIn(-MAX_SUBTITLE_SHIFT, MAX_SUBTITLE_SHIFT)

/** The next height of the subtitle, up (1) or down (-1). */
fun stepLift(lift: Int, by: Int): Int = SUBTITLE_LIFTS[(SUBTITLE_LIFTS.indexOf(lift).coerceAtLeast(0) + by).coerceIn(SUBTITLE_LIFTS.indices)]

fun Format.lift(lift: Int): String = if (lift == 0) "پیش‌فرض" else "${num(lift)}٪ بالاتر"

/** How much higher that is on a player of this height. */
fun liftBy(lift: Int, height: Int): Int = round(height * lift / 100.0)
