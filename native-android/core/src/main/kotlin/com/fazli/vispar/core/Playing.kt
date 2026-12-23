package com.fazli.vispar.core

import kotlin.math.floor
import kotlinx.serialization.Serializable

/** The rules of the player that need no player: what to try after a failure, what to say, what comes next. */

private val SOURCE_FAILURE = Regex("401|403|404|cleartext|not_supported|unsupported|decode|codec|format|demux", RegexOption.IGNORE_CASE)
private val NETWORK_FAILURE = Regex("network|timed? ?out|connect|unknownhost|unresolved|(?<![A-Za-z0-9_])50[0234](?![A-Za-z0-9_])", RegexOption.IGNORE_CASE)

/** source: this file will not play. network: it may, in a moment. */
fun failureKind(message: String): String = when {
    SOURCE_FAILURE.containsMatchIn(message) -> "source"
    NETWORK_FAILURE.containsMatchIn(message) -> "network"
    else -> "unknown"
}

/** The other files of the same film: lower qualities from the best down, then the higher ones. A trailer has none. */
fun alternatives(current: Source, sources: List<Source>, failed: List<String>): List<Source> {
    if (isTrailer(current)) return emptyList()
    val seen = (failed + current.url).toMutableSet()
    val rank = qualityRank(current.quality)
    return sources.filter { it.url.isNotEmpty() && it.url !in seen && !isTrailer(it) && seen.add(it.url) }
        .sortedByDescending { s -> qualityRank(s.quality).let { if (it > rank) -it else it } }
}

/** What to try next without asking, or null. Never a higher quality: that would spend the viewer's data. */
fun recovery(current: Source, sources: List<Source>, failed: List<String>, message: String): Source? {
    if (failed.size >= 2) return null
    if (failed.isEmpty() && failureKind(message) == "network") return current
    val rank = qualityRank(current.quality)
    return alternatives(current, sources, failed).find { qualityRank(it.quality) in 1..rank }
}

/** For a report. Only fixed words and numbers: a message can hold a signed address. */
fun diagnostic(platform: String, source: Source, message: String, attempt: Int, position: Double): String = listOf(
    "Vispar $platform",
    "error=${failureKind(message)}",
    "format=${containerOf(source) ?: "unknown"}",
    "resolution=${qualityRank(source.quality).takeIf { it > 0 } ?: "unknown"}",
    "attempt=$attempt",
    "position=${floor(position).toLong()}",
).joinToString("\n")

@Serializable
data class PlaybackHint(val title: String, val body: String)

private val UNREACHABLE = Regex("timeout|timed out|unable to connect|unknownhost|unresolved|connect|network")
private val REFUSED = Regex("response code: 40[13]|403|401")
private val GONE = Regex("response code: 404|404|response code: 410")
private val UNPLAYABLE = Regex("decoder|decode|codec|format|unsupported|not_supported|not supported|demuxer|exceeds")

fun explainPlaybackError(message: String?): PlaybackHint {
    val m = message.orEmpty().lower()
    return when {
        "cleartext" in m -> PlaybackHint("اتصال HTTP مسدود است", "این نسخه‌ی برنامه اجازه‌ی اتصال HTTP را ندارد. آخرین نسخه را نصب کنید.")
        UNREACHABLE.containsMatchIn(m) -> PlaybackHint("به سرور فایل نرسیدیم", "سرور فایل جواب نمی‌دهد یا از شبکه‌ی شما در دسترس نیست (فیلترینگ، VPN یا قطعی). اینترنت و VPN را بررسی کنید یا کیفیت دیگری را امتحان کنید.")
        REFUSED.containsMatchIn(m) -> PlaybackHint("سرور اجازه‌ی دسترسی نداد", "سرور فایل این درخواست را رد کرد. با پلیر دیگر یا دانلودر امتحان کنید.")
        GONE.containsMatchIn(m) -> PlaybackHint("فایل روی سرور پیدا نشد", "لینک این کیفیت دیگر معتبر نیست. کیفیت دیگری را امتحان کنید.")
        UNPLAYABLE.containsMatchIn(m) -> PlaybackHint("قالب یا کدک پشتیبانی نمی‌شود", "دستگاه نمی‌تواند این کدک (مثلاً HEVC یا DTS) را پخش کند. با VLC یا MX Player پخش کنید.")
        else -> PlaybackHint("پخش این فایل ممکن نشد", "اینترنت و VPN را بررسی کنید، کیفیت دیگری را امتحان کنید یا با پلیر دیگر پخش کنید.")
    }
}

@Serializable
enum class BackStep { CLOSE_MENU, HIDE_CONTROLS }

/** What the "back" key does before it leaves the player. On a phone the controls come with every touch, so there it does not hide them. */
fun backStep(menu: Boolean, controls: Boolean, playing: Boolean, ended: Boolean, tv: Boolean): BackStep? = when {
    menu -> BackStep.CLOSE_MENU
    tv && controls && playing && !ended -> BackStep.HIDE_CONTROLS
    else -> null
}

/** How long the controls stay after the last touch, in ms, or null to keep them: a screen reader finds nothing else on the page. */
fun hideDelay(playing: Boolean, busy: Boolean, tv: Boolean, screenReader: Boolean): Int? = when {
    !playing || busy || screenReader -> null
    tv -> 5500
    else -> 3500
}

/** Is someone watching, or waiting for the film to come up? A paused film that still loads is neither. */
fun needsScreen(playing: Boolean, loading: Boolean, searching: Boolean, paused: Boolean, ended: Boolean): Boolean =
    !ended && (playing || searching || (loading && !paused))

data class NextEpisode(val context: PlayContext, val sources: List<Source>, val label: String)

/** What is playing and what comes after it. */
data class Resolved(val sources: List<Source> = emptyList(), val episode: EpisodeRef? = null, val next: NextEpisode? = null, val subtitle: String = "")

/** Finds an episode by its number, or by its place when it has none. */
fun resolveEpisode(id: Long, title: String, seasons: List<Season>, seasonIndex: Int, episodeIndex: Int, episodeId: Long?, format: Format): Resolved {
    fun name(s: Int, e: Int): String {
        val season = seasons[s]
        val episode = season.episodes[e]
        return joinMeta(
            if (season.title.isEmpty()) "فصل ${format.num(s + 1)}" else format.num(season.title),
            "قسمت ${format.num(e + 1)}",
            format.num(episode.title),
        )
    }

    val (s, e) = locateEpisode(seasons, seasonIndex, episodeIndex, episodeId)
    val season = seasons.getOrNull(s) ?: return Resolved()
    val episode = season.episodes.getOrNull(e)
    val after = when {
        e + 1 in season.episodes.indices -> s to e + 1
        !seasons.getOrNull(s + 1)?.episodes.isNullOrEmpty() -> s + 1 to 0
        else -> null
    }
    return Resolved(
        episode?.sources.orEmpty(),
        episode?.let { EpisodeRef(s, e, if (it.id != 0L) it.id else s * 1000L + e, it.title) },
        after?.let { (ns, ne) -> NextEpisode(PlayContext(ContentType.SERIE, id, title, ns, ne), seasons[ns].episodes[ne].sources, name(ns, ne)) },
        if (episode == null) "" else name(s, e),
    )
}
