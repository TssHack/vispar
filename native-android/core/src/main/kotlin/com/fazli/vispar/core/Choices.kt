package com.fazli.vispar.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement

/** Enough to find the same sound again in another file. */
@Serializable
data class AudioChoice(val language: String, val label: String)

/** What the viewer chose for a title. A series has one entry for all of its episodes. */
@Serializable
data class PlaybackChoice(val audio: AudioChoice? = null, val rate: Double? = null, val quality: String? = null)

@Serializable
data class AudioTrack(val language: String = "", val label: String = "", val name: String = "") {
    internal val text: String get() = name.ifEmpty { label }.jsTrim()
}

private const val MAX_CHOICES = 300
private const val END = "(?![A-Za-z0-9_])"

/** Files name one language in different ways: two letters, three letters, or a word. */
private val LANGUAGES = listOf(
    "fa" to "^(fa|fas|per)$END|farsi|persian|فارسی|پارسی",
    "en" to "^(en|eng)$END|english|انگلیسی",
    "ar" to "^(ar|ara)$END|arabic|عربی",
    "tr" to "^(tr|tur)$END|turkish|ترکی",
    "ko" to "^(ko|kor)$END|korean|کره.?ای",
    "ja" to "^(ja|jpn)$END|japanese|ژاپنی",
    "hi" to "^(hi|hin)$END|hindi|هندی",
    "zh" to "^(zh|zho|chi)$END|chinese|چینی",
    "fr" to "^(fr|fra|fre)$END|french|فرانسوی",
    "de" to "^(de|deu|ger)$END|german|آلمانی",
    "es" to "^(es|spa)$END|spanish|اسپانیایی",
    "it" to "^(it|ita)$END|italian|ایتالیایی",
    "ru" to "^(ru|rus)$END|russian|روسی",
).map { (code, pattern) -> code to Regex(pattern, RegexOption.IGNORE_CASE) }

private val NO_LANGUAGE = setOf("", "und", "unknown", "null", "none")

private fun languageOf(track: AudioTrack) = languageCode(track.language, track.text)

/** The two letters of a language, from the tag of a track or else from its name. Empty when neither says one. */
internal fun languageCode(language: String, name: String = ""): String {
    // The tag first: a name such as "English (Persian dub)" speaks of two languages.
    val tag = language.jsTrim()
    for (value in listOf(tag, name)) LANGUAGES.find { (_, pattern) -> pattern.containsMatchIn(value) }?.let { return it.first }
    return if (tag.lower() in NO_LANGUAGE) "" else tag.lower().split('-', '_').first()
}

fun describeAudio(track: AudioTrack) = AudioChoice(languageOf(track), track.text)

/** The index of the track that matches an earlier choice, or -1 to leave the file's own default alone. */
fun findAudio(tracks: List<AudioTrack>, choice: AudioChoice): Int {
    val same = tracks.indices.filter { choice.language.isEmpty() || languageOf(tracks[it]) == choice.language }
    val named = if (choice.label.isEmpty()) null else same.find { tracks[it].text == choice.label }
    return named ?: (if (choice.language.isEmpty()) -1 else same.firstOrNull() ?: -1)
}

private fun JsonObject.string(name: String) = (get(name) as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonObject.finite(name: String) = (get(name) as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }

fun readPlaybackChoices(json: JsonElement?): Map<String, PlaybackChoice> = (json as? JsonObject).orEmpty().mapNotNull { (key, value) ->
    val o = value as? JsonObject ?: return@mapNotNull null
    val audio = (o["audio"] as? JsonObject)?.let { a -> a.string("language")?.let { language -> a.string("label")?.let { AudioChoice(language, it) } } }
    val choice = PlaybackChoice(audio, o.finite("rate")?.takeIf { it in 0.25..3.0 }, o.string("quality")?.takeIf { it.isNotEmpty() })
    if (choice == PlaybackChoice()) null else key to choice
}.toMap()

/** Changes one entry and moves it to the end, so that the oldest ones are dropped over the limit. */
private fun <V> Map<String, V>.withLast(key: String, value: V, max: Int): Map<String, V> =
    LinkedHashMap(this).apply {
        remove(key)
        put(key, value)
        keys.take(maxOf(0, size - max)).forEach(::remove)
    }

fun Map<String, PlaybackChoice>.remember(key: String, change: (PlaybackChoice) -> PlaybackChoice): Map<String, PlaybackChoice> =
    withLast(key, change(get(key) ?: PlaybackChoice()), MAX_CHOICES)

/** The subtitle of one title or episode, so that the viewer is asked once. */
@Serializable
data class SubtitleChoice(val url: String? = null, val language: String? = null, val offsetMs: Double? = null, val off: Boolean? = null)

private const val MAX_SUBTITLES = 500
private const val MAX_OFFSET_MS = 30_000.0

fun writePlaybackChoices(all: Map<String, PlaybackChoice>): JsonElement = StoreJson.encodeToJsonElement(all)

fun writeSubtitleChoices(all: Map<String, SubtitleChoice>): JsonElement = StoreJson.encodeToJsonElement(all)

fun readSubtitleChoices(json: JsonElement?): Map<String, SubtitleChoice> = (json as? JsonObject).orEmpty().mapNotNull { (key, value) ->
    val o = value as? JsonObject ?: return@mapNotNull null
    key to SubtitleChoice(
        o.string("url")?.takeIf { it.isNotEmpty() },
        o.string("language")?.takeIf { it.isNotEmpty() },
        o.finite("offsetMs")?.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS),
        true.takeIf { (o["off"] as? JsonPrimitive)?.let { p -> !p.isString && p.content == "true" } == true },
    )
}.toMap()

fun Map<String, SubtitleChoice>.rememberSubtitle(key: String, change: (SubtitleChoice) -> SubtitleChoice): Map<String, SubtitleChoice> =
    withLast(key, change(get(key) ?: SubtitleChoice()), MAX_SUBTITLES)
