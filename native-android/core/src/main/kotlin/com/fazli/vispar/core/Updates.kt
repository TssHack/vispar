package com.fazli.vispar.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Which release is newer and which of its files fits, and the messages and updates that the server sends. */

private val VERSION = Regex("([0-9]+)(?:\\.([0-9]+))?(?:\\.([0-9]+))?")

/** "v2.1.0", "2.1" and "release-2.1.0-beta" are 2, 1, 0. Null without any number. */
fun parseVersion(text: String?): List<Long>? {
    val found = VERSION.find(text ?: return null) ?: return null
    return found.groupValues.drop(1).map { if (it.isEmpty()) 0 else it.toLongOrNull() ?: Long.MAX_VALUE }
}

/** Like `compareTo`. What is not a version comes first. */
fun compareVersions(a: String?, b: String?): Int {
    val x = parseVersion(a)
    val y = parseVersion(b)
    if (x == null || y == null) return (if (x == null) 0 else 1) - (if (y == null) 0 else 1)
    return x.zip(y) { m, n -> m.compareTo(n) }.firstOrNull { it != 0 } ?: 0
}

/** The newest published release, if it is newer than this app. */
fun findUpdate(releases: List<Release>, current: String): Release? = releases
    .filter { !it.draft && !it.prerelease && parseVersion(it.tagName) != null }
    .sortedWith { a, b -> compareVersions(b.tagName, a.tagName) }
    .firstOrNull()
    ?.takeIf { compareVersions(it.tagName, current) > 0 }

private val ReleaseAsset.isForTv get() = "tv" in name.lower()

/** The APK of this device. Phones and TVs have their own; those for x86 alone are for emulators. */
fun pickAsset(assets: List<ReleaseAsset>, tv: Boolean): ReleaseAsset? {
    val installable = assets.filter { it.name.lower().endsWith(".apk") && "x86" !in it.name.lower() }
    return installable.find { it.isForTv == tv } ?: installable.firstOrNull()
}

/**
 * Whether an update of the server is for this device. One APK is for both, unless its name says "tv" or "phone":
 * `pickAsset` would settle for the wrong one.
 */
fun hasOwnFile(assets: List<ReleaseAsset>, tv: Boolean): Boolean {
    val file = pickAsset(assets, tv) ?: return false
    return if (tv) file.isForTv || "phone" !in file.name.lower() else !file.isForTv
}

/** A message the owner sent from the server. */
@Serializable
data class Notice(
    val id: String,
    val title: String,
    val body: String,
    /** A page of the app (`/movie/12`) or an https address. */
    val url: String?,
    val button: String?,
    val notify: Boolean,
    /** It opens over the page instead of lying on the home page. */
    val popup: Boolean,
    val platforms: List<String>?,
    val minVersion: String?,
    val maxVersion: String?,
    val startsAt: Long,
    val endsAt: Long?,
)

/** An update sent from the server. Older versions cannot put a `required` one off. */
@Serializable
data class SentRelease(val release: Release, val required: Boolean)

@Serializable
data class Feed(val notices: List<Notice> = emptyList(), val releases: List<SentRelease> = emptyList())

private fun JsonElement?.words(): String = (this as? JsonPrimitive)?.takeIf { it.isString }?.content?.jsTrim().orEmpty()
private fun JsonElement?.yes(): Boolean = this is JsonPrimitive && !isString && content == "true"

/** `//host` and `/\host` are other sites written like a page of the app. */
fun isAppPage(url: String): Boolean = url.startsWith("/") && url.getOrNull(1) != '/' && url.getOrNull(1) != '\\'

private fun isHttps(url: String): Boolean {
    if (!url.startsWith("https://", ignoreCase = true)) return false
    val rest = url.substring(8)
    val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }.let { if (it < 0) rest.length else it }
    return end > 0 && rest.substring(0, end).none { it.isJsSpace() || it == '@' || it == '\\' }
}

private val TIME = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})(?:T([0-9]{2}):([0-9]{2})(?::([0-9]{2})(?:\\.([0-9]{1,9}))?)?(?:Z|([+-])([0-9]{2}):([0-9]{2})))?")

/** A date of the server in milliseconds. `java.time` is missing on Android 7. */
fun parseTime(text: String): Long? {
    val g = TIME.matchEntire(text)?.groupValues ?: return null
    fun n(i: Int) = g[i].toLongOrNull() ?: 0
    val (year, month, day) = Triple(n(1), n(2), n(3))
    val leap = year % 4 == 0L && (year % 100 != 0L || year % 400 == 0L)
    val last = when (month) { 2L -> if (leap) 29 else 28; 4L, 6L, 9L, 11L -> 30; else -> 31 }
    if (month !in 1..12 || day !in 1..last || n(4) > 23 || n(5) > 59 || n(6) > 59 || n(9) > 23 || n(10) > 59) return null
    // Days since 1970, counted in years that start in March.
    val y = if (month <= 2) year - 1 else year
    val era = Math.floorDiv(y, 400L)
    val ofEra = y - era * 400
    val ofYear = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
    val days = era * 146_097 + ofEra * 365 + ofEra / 4 - ofEra / 100 + ofYear - 719_468
    val offset = (n(9) * 60 + n(10)) * if (g[8] == "-") -1 else 1
    return ((days * 24 + n(4)) * 60 + n(5) - offset) * 60_000 + n(6) * 1000 + g[7].padEnd(3, '0').take(3).toLong()
}

private fun parseNotice(o: JsonObject): Notice? {
    val id = o["id"].words()
    val title = o["title"].words()
    val body = o["body"].words()
    val startsAt = parseTime(o["startsAt"].words())
    if (id.isEmpty() || title.isEmpty() || body.isEmpty() || startsAt == null) return null
    // An unknown limit means the message is not meant for this app as it is: better leave it out than show it to everyone.
    val endsAt = if ("endsAt" in o) parseTime(o["endsAt"].words()) ?: return null else null
    fun version(name: String): String? = if (name in o) o[name].words() else null
    val (min, max) = version("minVersion") to version("maxVersion")
    if (listOfNotNull(min, max).any { parseVersion(it) == null }) return null
    if ("platforms" in o && o["platforms"] !is JsonArray) return null
    val url = o["url"].words().takeIf { isAppPage(it) || isHttps(it) }
    return Notice(
        id, title, body, url,
        button = if (url == null) null else o["button"].words().ifEmpty { null },
        notify = o["notify"].yes(),
        popup = o["popup"].yes(),
        platforms = (o["platforms"] as? JsonArray)?.map { it.words() },
        minVersion = min, maxVersion = max, startsAt = startsAt, endsAt = endsAt,
    )
}

private fun parseSentRelease(o: JsonObject): SentRelease? {
    val version = o["version"].words()
    if (parseVersion(version) == null) return null
    val files = o["files"].items { f ->
        val size = (f["size"] as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull() ?: 0.0
        ReleaseAsset(f["name"].words(), f["url"].words(), size.toLong()).takeIf { it.name.isNotEmpty() && isHttps(it.url) }
    }
    if (files.isEmpty()) return null
    return SentRelease(Release("v$version", "v$version", o["notes"].words(), "", o["publishedAt"].words(), prerelease = false, draft = false, files), o["required"].yes())
}

/** What cannot be read is left out. */
fun parseFeed(json: JsonElement): Feed {
    val o = json as? JsonObject ?: return Feed()
    return Feed(o["notices"].items(::parseNotice), o["releases"].items(::parseSentRelease))
}

/** The messages for this device, the newest first. */
fun noticesFor(notices: List<Notice>, tv: Boolean, version: String, now: Long): List<Notice> = notices
    .filter { n ->
        n.startsAt <= now && (n.endsAt == null || n.endsAt > now) &&
            (n.platforms == null || (if (tv) "tv" else "android") in n.platforms) &&
            (n.minVersion == null || compareVersions(version, n.minVersion) >= 0) &&
            (n.maxVersion == null || compareVersions(version, n.maxVersion) <= 0)
    }
    .sortedByDescending { it.startsAt }

/**
 * The newest update of both sources. One from the server counts only on devices it has a file for, and wins
 * over the entry of GitHub for the same version. A required one is offered even beside a newer release of
 * GitHub: its file is the one the owner chose, and GitHub may be out of reach.
 */
fun offerUpdate(github: List<Release>, server: List<SentRelease>, version: String, tv: Boolean): SentRelease? {
    val sent = server.filter { hasOwnFile(it.release.assets, tv) }
    val all = sent.map { it.release }
    findUpdate(sent.filter { it.required }.map { it.release }, version)?.let { return SentRelease(findUpdate(all, version) ?: it, true) }
    val own = all.map { parseVersion(it.tagName) }.toSet()
    return findUpdate(all + github.filter { parseVersion(it.tagName) !in own }, version)?.let { SentRelease(it, false) }
}

/**
 * Whether the update should come to the front by itself: once for each version, and never again after it was put
 * off or skipped. Without the server an update may be the way back to it, so it is shown even if it was skipped.
 * The answer is a mark to remember, which `last` hands back.
 */
fun updateToShow(offer: SentRelease?, skipped: String?, dismissed: String?, last: String?, serverDown: Boolean): String? {
    val tag = offer?.release?.tagName ?: return null
    if (offer.required) return "$tag:required".takeIf { it != last }
    if (dismissed == tag || !serverDown && skipped == tag) return null
    return (if (serverDown) "$tag:server" else "$tag:online").takeIf { it != last && last != "$tag:server" }
}

/** Android and JavaScript do not agree on what a space is. */
private const val SPACE = "[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]"
private val HEADING = Regex("^#{1,6}$SPACE*", RegexOption.MULTILINE)
private val BOLD = Regex("\\*\\*(.+?)\\*\\*")
private val CODE = Regex("`([^`]+)`")
private val LINK = Regex("\\[([^\\]]+)\\]\\([^)]+\\)")
private val BULLET = Regex("^$SPACE*[-*]$SPACE+", RegexOption.MULTILINE)

/** Release notes are Markdown; this is plain text that reads well. */
fun cleanNotes(markdown: String): String = markdown
    .replace("\r", "")
    .replace(HEADING, "")
    .replace(BOLD, "$1")
    .replace(CODE, "$1")
    .replace(LINK, "$1")
    .replace(BULLET, "• ")
    .jsTrim()
