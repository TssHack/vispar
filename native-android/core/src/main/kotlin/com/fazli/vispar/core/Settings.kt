package com.fazli.vispar.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class HomeSections(
    val continueWatching: Boolean = true,
    val myList: Boolean = true,
    val topRated: Boolean = true,
    val movies: Boolean = true,
    val series: Boolean = true,
    val genres: Boolean = true,
)

/** Choices are kept as the words of the Expo app, which reads the same store. */
@Serializable
data class Settings(
    /** amber, coral, teal, violet, rose */
    val accent: String = "amber",
    /** compact, normal, large */
    val density: String = "normal",
    /** fa, en */
    val digits: String = "fa",
    val reduceMotion: Boolean = false,
    val showRatings: Boolean = true,
    /** best, 2160, 1080, 720, 480 */
    val defaultQuality: String = "best",
    /** internal, ask, or the id of another app */
    val playerMode: String = "internal",
    val playbackEngine: String = "auto",
    /** ask, system, or the id of another app */
    val downloaderMode: String = "ask",
    val autoplayNext: Boolean = true,
    val autoResume: Boolean = false,
    val skipSeconds: Int = 10,
    /** contain, cover, fill */
    val videoFit: String = "contain",
    val heroAuto: Boolean = true,
    val notifyNewContent: Boolean = false,
    val notifyEpisodes: Boolean = true,
    val notifyNotices: Boolean = true,
    val subtitlesEnabled: Boolean = true,
    /** auto, fa, en */
    val subtitleLanguage: String = "fa",
    /** sm, md, lg */
    val subtitleSize: String = "md",
    /** none, soft, solid */
    val subtitleBackground: String = "soft",
    /** Percent of the player's height above the usual place. */
    val subtitleLift: Int = 0,
    val subtitleAutoProbe: Boolean = true,
    val home: HomeSections = HomeSections(),
)

val SUBTITLE_LIFTS = listOf(0, 10, 20, 30, 40)

/** Settings saved by any version. What is missing or not a choice falls back to its default. */
fun readSettings(json: JsonElement?): Settings {
    val o = json as? JsonObject ?: JsonObject(emptyMap())
    val d = Settings()
    fun JsonObject.flag(name: String, default: Boolean) = (get(name) as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toBooleanStrictOrNull() ?: default
    fun word(name: String, default: String, choices: Set<String>? = null) =
        (o[name] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { if (choices == null) it.isNotEmpty() else it in choices } ?: default
    fun number(name: String, default: Int, choices: List<Int>) = (o[name] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.let { n -> choices.find { it.toDouble() == n } } ?: default

    val home = o["home"] as? JsonObject ?: JsonObject(emptyMap())
    // Version 2.0 had a switch for other players instead of a mode.
    val oldPlayer = if (o.flag("externalPlayer", false) && "playerMode" !in o) "ask" else d.playerMode
    return Settings(
        accent = word("accent", d.accent, setOf("amber", "coral", "teal", "violet", "rose")),
        density = word("density", d.density, setOf("compact", "normal", "large")),
        digits = word("digits", d.digits, setOf("fa", "en")),
        reduceMotion = o.flag("reduceMotion", d.reduceMotion),
        showRatings = o.flag("showRatings", d.showRatings),
        defaultQuality = word("defaultQuality", d.defaultQuality, setOf("best", "2160", "1080", "720", "480")),
        playerMode = word("playerMode", oldPlayer),
        playbackEngine = word("playbackEngine", d.playbackEngine, setOf("auto", "system", "vlc", "mpv")),
        downloaderMode = word("downloaderMode", d.downloaderMode),
        autoplayNext = o.flag("autoplayNext", d.autoplayNext),
        autoResume = o.flag("autoResume", d.autoResume),
        skipSeconds = number("skipSeconds", d.skipSeconds, listOf(10, 15, 30)),
        videoFit = word("videoFit", d.videoFit, setOf("contain", "cover", "fill")),
        heroAuto = o.flag("heroAuto", d.heroAuto),
        notifyNewContent = o.flag("notifyNewContent", d.notifyNewContent),
        notifyEpisodes = o.flag("notifyEpisodes", d.notifyEpisodes),
        notifyNotices = o.flag("notifyNotices", d.notifyNotices),
        subtitlesEnabled = o.flag("subtitlesEnabled", d.subtitlesEnabled),
        subtitleLanguage = word("subtitleLanguage", d.subtitleLanguage, setOf("auto", "fa", "en")),
        subtitleSize = word("subtitleSize", d.subtitleSize, setOf("sm", "md", "lg")),
        subtitleBackground = word("subtitleBackground", d.subtitleBackground, setOf("none", "soft", "solid")),
        subtitleLift = number("subtitleLift", d.subtitleLift, SUBTITLE_LIFTS),
        subtitleAutoProbe = o.flag("subtitleAutoProbe", d.subtitleAutoProbe),
        home = HomeSections(
            continueWatching = home.flag("continueWatching", true),
            myList = home.flag("myList", true),
            topRated = home.flag("topRated", true),
            movies = home.flag("movies", true),
            series = home.flag("series", true),
            genres = home.flag("genres", true),
        ),
    )
}

/** Keeps what other versions stored beside the settings of this one. */
fun writeSettings(settings: Settings, stored: JsonElement?): JsonElement =
    JsonObject((stored as? JsonObject).orEmpty() + (StoreJson.encodeToJsonElement(Settings.serializer(), settings) as JsonObject))
