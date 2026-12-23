package com.fazli.vispar.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The TypeScript rules wrote these answers (tests/native-golden.test.ts). This copy has to give the same
 * ones. If a file changed, a rule changed there: change it here too.
 */
class GoldenTest {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private class Args(val json: Json, val list: JsonArray) {
        operator fun get(i: Int): JsonElement = list[i]
        fun text(i: Int): String = list[i].jsonPrimitive.content
        fun textOrNull(i: Int): String? = list[i].jsonPrimitive.contentOrNull
        fun int(i: Int): Int = list[i].jsonPrimitive.int
        fun format(): Format = Format(latin = list[0].jsonPrimitive.boolean)
        inline fun <reified T> of(i: Int): T = json.decodeFromJsonElement(list[i])
    }

    private inline fun <reified T> out(value: T): JsonElement = json.encodeToJsonElement(value)
    private fun ids(list: List<Poster>) = out(list.map { it.id })

    private fun rotation(steps: JsonArray): List<List<String>> {
        val servers = listOf(Endpoint("https://own.test/api", "k"), Endpoint("https://public.test/api", ""))
        var clock = 1000L
        val rotation = Rotation(servers) { clock }
        return steps.map { step ->
            val (what, n) = step.jsonArray
            when (what.jsonPrimitive.content) {
                "at" -> clock = n.jsonPrimitive.long
                "failed" -> rotation.failed(servers[n.jsonPrimitive.int])
                else -> rotation.worked(servers[n.jsonPrimitive.int])
            }
            rotation.order().map { it.base }
        }
    }

    /** The titles that the search cases look through. */
    private var known = emptyList<Poster>()

    private fun readKnown(list: JsonArray): Int {
        known = list.map { row ->
            val (id, title, year, description) = row.jsonArray
            Poster(
                id.jsonPrimitive.long, ContentType.MOVIE, title.jsonPrimitive.content, description.jsonPrimitive.content, year.jsonPrimitive.int,
                0.0, 0.0, null, "", "", emptyList(), emptyList(), emptyList(),
            )
        }
        return known.size
    }

    private val rules: Map<String, (Args) -> JsonElement> = mapOf(
        "parsePosters" to { a -> out(parsePosters(a[0], a.of(1))) },
        "parseSearch" to { a -> out(parseSearch(a[0])) },
        "parseSeasons" to { a -> out(parseSeasons(a[0])) },
        "parseReleases" to { a -> out(parseReleases(a[0])) },
        "playablePosters" to { a -> out(playablePosters(a.of(0))) },
        "playableSeasons" to { a -> out(playableSeasons(a.of(0))) },
        "endpointsFor" to { a -> out(endpointsFor(a.textOrNull(0), a.textOrNull(1), "https://public.test/api/")) },
        "rotation" to { a -> out(rotation(a[0].jsonArray)) },
        "num" to { a -> out(a.format().num(a.text(1))) },
        "version" to { a -> out(a.format().version(a.text(1))) },
        "clock" to { a -> out(a.format().clock(a[1].jsonPrimitive.double)) },
        "score" to { a -> out(a.format().score(a[1].jsonPrimitive.double)) },
        "timeAgo" to { a -> out(a.format().ago(a[1].jsonPrimitive.double.toLong())) },
        "year" to { a -> out(a.format().year(a.int(1))) },
        "joinMeta" to { a -> out(joinMeta(*a.of<List<String?>>(0).toTypedArray())) },
        "qualityRank" to { a -> out(qualityRank(a.text(0))) },
        "qualityLabel" to { a -> out(qualityLabel(a.text(0))) },
        "shortQuality" to { a -> out(shortQuality(a.text(0))) },
        "containerOf" to { a -> out(containerOf(a.of(0))) },
        "isStreamOnly" to { a -> out(isStreamOnly(a.of(0))) },
        "isTrailer" to { a -> out(isTrailer(a.of(0))) },
        "sortSources" to { a -> out(sortSources(a.of(0))) },
        "pickSource" to { a -> out(pickSource(a.of(0), a.text(1), a.textOrNull(2))) },
        "clampSeason" to { a -> out(clampSeason(a.int(0), a.int(1))) },
        "locateEpisode" to { a -> a.of<LastEpisode>(1).let { r -> out(locateEpisode(a.of(0), r.seasonIndex, r.episodeIndex, r.episodeId).toList()) } },
        "nextUp" to { a -> out(nextUp(a.of(0), a.of<LastEpisode?>(1))) },
        "known" to { a -> out(readKnown(a[0].jsonArray)) },
        "cleanQuery" to { a -> out(cleanQuery(a.text(0))) },
        "compactText" to { a -> out(compactText(a.text(0))) },
        "normalizeWords" to { a -> out(normalizeWords(a.text(0))) },
        "splitCompound" to { a -> out(splitCompound(a.text(0))) },
        "startsAtWordBoundary" to { a -> out(startsAtWordBoundary(a.text(0), a.text(1))) },
        "titleMatches" to { a -> out(titleMatches(a.text(0), a.text(1))) },
        "fallbackPlans" to { a -> out(fallbackPlans(a.text(0), known.take(a.int(1)))) },
        "matchCached" to { a -> ids(matchCached(known, a.text(0))) },
        "rankResults" to { a -> ids(rankResults(known + known[3], a.text(0))) },
        "applyFilters" to { a -> ids(applyFilters(a.of(0), a.of(1))) },
        "activeCount" to { a -> out(a.of<Filters>(0).activeCount) },
        "optionsFrom" to { a -> out(optionsFrom(a.of(0))) },
        "pageFailed" to { a -> out(pageFailed(a.of(0))) },
        "loadsMore" to { a -> out(loadsMore(a.of(0))) },
        "searchesOn" to { a ->
            val s = a[1].jsonObject
            out(searchesOn(a.of(0), s.getValue("filtering").jsonPrimitive.boolean, s.getValue("found").jsonPrimitive.int, s.getValue("pages").jsonPrimitive.int))
        },
    )

    private fun library(e: JsonElement) = readLibrary(e)
    private fun toggled(l: Library, p: SavedPoster, now: Long) = l.withFavorite(p, !l.isFavorite(p.type, p.id), now)
    private fun Args.saved(i: Int): SavedPoster = of<Poster>(i).saved()

    private fun Merged.shape() = JsonObject(
        mapOf(
            "addedFavorites" to out(addedFavorites), "addedProgress" to out(addedProgress), "updatedProgress" to out(updatedProgress),
            "favorites" to out(library.favorites), "keys" to out(library.progress.keys.sorted()), "film" to out(library.progress["movie:1"]),
        ),
    )

    private fun BackupResult.shape() = when (this) {
        is BackupResult.Read -> JsonObject(mapOf("ok" to JsonPrimitive(true), "library" to out(library)))
        is BackupResult.Failed -> JsonObject(mapOf("ok" to JsonPrimitive(false), "reason" to JsonPrimitive(problem.key)))
    }

    private inline fun <reified V> Map<String, V>.rows(): JsonElement = JsonArray(entries.map { (k, v) -> JsonArray(listOf(JsonPrimitive(k), out(v))) })

    private val storeRules: Map<String, (Args) -> JsonElement> = mapOf(
        "progressKey" to { a -> out(progressKey(a.of(0), a.of(1), a.of(2))) },
        "isFinished" to { a -> out(times(a[0]).finished) },
        "canResume" to { a -> out(times(a[0]).resumable) },
        "toggleFavorite" to { a -> out(toggled(library(a[1]), a.saved(2), a.of(0))) },
        "saveProgress" to { a -> out(library(a[1]).withProgress(a.saved(2), a.of(3), a.of(4), a.of(5), a.of(0))) },
        "saveProgressFull" to { a ->
            fun film(id: Long) = SavedPoster(id, ContentType.MOVIE, "", "", "", 0, 0.0, emptyList())
            val full = (0 until a.int(0)).map { Progress("movie:${1000 + it}", film(1000L + it), null, 100.0, 6000.0, it * 7L % 300) }
            out(Library(progress = full.associateBy { it.key }).withProgress(film(1), null, 9.0, 6000.0, a.of(1)).progress.keys.sorted())
        },
        "continueWatching" to { a -> out(library(a[0]).continueWatching().map { it.key }) },
        "history" to { a -> out(library(a[0]).history().map { it.key }) },
        "lastEpisode" to { a ->
            library(a[0]).lastEpisode(a.of(1))?.let { JsonArray(listOf(out(it.seasonIndex), out(it.episodeIndex), out(it.finished), out(it.episodeId))) } ?: JsonNull
        },
        "findSaved" to { a -> out(library(a[0]).find(a.of(1), a.of(2))?.title) },
        "buildBackup" to { a -> json.parseToJsonElement(buildBackup(library(a[0]), a.of(1))) },
        "parseBackup" to { a -> parseBackup(a.text(0)).shape() },
        "mergeLibrary" to { a -> mergeLibrary(library(a[0]), library(a[1])).shape() },
        "readSettings" to { a -> out(readSettings(a[0])) },
        "describeAudio" to { a -> out(describeAudio(a.of(0))) },
        "findAudio" to { a -> out(findAudio(a.of(0), a.of(1))) },
        "readPlaybackChoices" to { a -> out(readPlaybackChoices(a[0])) },
        "rememberPlayback" to { a ->
            val patch = a.of<PlaybackChoice>(2)
            a.of<Map<String, PlaybackChoice>>(0).remember(a.text(1)) { it.copy(rate = patch.rate ?: it.rate, quality = patch.quality ?: it.quality) }.rows()
        },
        "rememberPlaybackFull" to { a ->
            out((0 until a.int(0)).associate { "k$it" to PlaybackChoice(rate = 2.0) }.remember(a.text(1)) { it.copy(rate = 1.0) }.keys.take(2))
        },
        "rememberSubtitle" to { a ->
            val patch = a.of<SubtitleChoice>(2)
            a.of<Map<String, SubtitleChoice>>(0).rememberSubtitle(a.text(1)) { it.copy(url = patch.url ?: it.url, offsetMs = patch.offsetMs ?: it.offsetMs) }.rows()
        },
        "normalizeSearch" to { a -> out(normalizeSearch(a.text(0))) },
        "addRecent" to { a -> out(addRecent(a.of(0), a.text(1))) },
        "removeRecent" to { a -> out(removeRecent(a.of(0), a.text(1))) },
        "readRecent" to { a -> out(readRecent(a[0])) },
        "parseDescription" to { a -> out(parseDescription(a.text(0))) },
    )

    private fun times(e: JsonElement) = e.jsonObject.let {
        Progress("", SavedPoster(1, ContentType.MOVIE, "", "", "", 0, 0.0, emptyList()), null, it.getValue("position").jsonPrimitive.double, it.getValue("duration").jsonPrimitive.double, 0)
    }

    /** 8 and 8.0 are one number, as in JavaScript, and a field that is null is as good as missing. */
    private fun plain(e: JsonElement): Any? = when (e) {
        is JsonNull -> null
        is JsonPrimitive -> if (e.isString) e.content else e.content.toBooleanStrictOrNull() ?: e.content.toDouble()
        is JsonArray -> e.map(::plain)
        is JsonObject -> e.mapValues { plain(it.value) }.filterValues { it != null }
    }

    private fun Args.slides(i: Int): Slides {
        val o = list[i].jsonObject
        fun posters(key: String) = json.decodeFromJsonElement<List<Poster>>(o.getValue(key))
        return Slides(posters("items"), o.getValue("index").jsonPrimitive.int, posters("latest"))
    }

    private fun answer(s: Slides): JsonElement = JsonArray(listOf(ids(s.items), JsonPrimitive(s.index), ids(s.latest)))

    private val shapes = mapOf(Shape.PHONE to "phone", Shape.TABLET to "tablet", Shape.WIDE to "desktop", Shape.TV to "tv")

    private val layoutRules: Map<String, (Args) -> JsonElement> = mapOf(
        "layout" to { a ->
            val l = windowLayout(a.int(0), a.int(1), a[2].jsonPrimitive.boolean, a.text(3))
            JsonArray(listOf(JsonPrimitive(shapes[l.shape]), JsonPrimitive(l.gutter), JsonPrimitive(l.posterWidth), JsonPrimitive(l.cardWidth)))
        },
        "gridMetrics" to { a -> out(gridMetrics(windowLayout(a.int(0), a.int(1), a[2].jsonPrimitive.boolean, a.text(3)))) },
        "libraryMetrics" to { a -> out(libraryMetrics(windowLayout(a.int(0), a.int(1), a[2].jsonPrimitive.boolean, a.text(3)))) },
        "titleMetrics" to { a -> out(titleMetrics(windowLayout(a.int(0), a.int(1), a[2].jsonPrimitive.boolean, a.text(3)))) },
        "similarTo" to { a -> ids(similarTo(a.of(0), a.of<List<Poster>>(1))) },
        "lookUp" to { a ->
            val pages = a.of<List<List<Poster>?>>(4)
            fun answer(list: List<Poster>?) = list ?: error("network")
            val found = runCatching { runBlocking { lookUp(a.of(0), a.of(1), a.textOrNull(2), { answer(a.of(3)) }, { if (it < pages.size) answer(pages[it]) else emptyList() }, a.int(5)) } }
            out(if (found.isFailure) "failed" else found.getOrNull()?.title)
        },
        "railMetrics" to { a -> out(railMetrics(a.int(0), a.int(1))) },
        "tvHeroHeight" to { a -> out(tvHeroHeight(a.int(0))) },
        "tvHeroTitleSize" to { a -> out(tvHeroTitleSize(a.int(0))) },
        "keepPlace" to { a ->
            JsonArray(keepPlace(a.of(0), a.of(1), a[2].jsonPrimitive.boolean).map { JsonArray(listOf(JsonPrimitive(it.type.key), JsonPrimitive(it.id))) })
        },
        "keepSlide" to { a -> answer(keepSlide(a.slides(0), a.of(1))) },
        "toSlide" to { a -> answer(toSlide(a.slides(0), a.int(1))) },
    )

    private fun bytes(base64: String): ByteArray = java.util.Base64.getDecoder().decode(base64)

    /** Reads a whole file the way the player does, and notes what it asked for. */
    private fun readMkv(file: ByteArray, from: Double): JsonElement = runBlocking {
        val asked = mutableListOf<List<Long>>()
        val read: ReadRange = { first, last ->
            asked += listOf(first, last)
            file.copyOfRange(minOf(first, file.size.toLong()).toInt(), minOf(last + 1, file.size.toLong()).toInt())
        }
        try {
            val index = readMkvIndex(read)
            val reports = mutableListOf<Int>()
            val cues = readMkvTrack(read, index, index.tracks.first(), from, atOnce = 1) { reports += it.size }
            JsonObject(mapOf("index" to out(index), "asked" to out(asked), "reports" to out(reports), "cues" to out(cues)))
        } catch (e: MkvUnusable) {
            JsonObject(mapOf("index" to JsonPrimitive(e.problem.key), "asked" to out(asked)))
        }
    }

    private fun Args.on(i: Int) = list[i].jsonPrimitive.boolean

    private val playerRules: Map<String, (Args) -> JsonElement> = mapOf(
        "failureKind" to { a -> out(failureKind(a.text(0))) },
        "explainPlaybackError" to { a -> out(explainPlaybackError(a.textOrNull(0))) },
        "alternatives" to { a -> out(alternatives(a.of(0), a.of(1), a.of(2))) },
        "recovery" to { a -> out(recovery(a.of(0), a.of(1), a.of(2), a.text(3))) },
        "diagnostic" to { a -> out(diagnostic(a.text(0), a.of(1), a.text(2), a.int(3), a.of(4))) },
        "backStep" to { a -> out(backStep(a.on(0), a.on(1), a.on(2), a.on(3), a.on(4))) },
        "hideDelay" to { a -> out(hideDelay(a.on(0), a.on(1), a.on(2), a.on(3))) },
        "needsScreen" to { a -> out(needsScreen(a.on(0), a.on(1), a.on(2), a.on(3), a.on(4))) },
        "resolveEpisode" to { a ->
            val r = resolveEpisode(9, "سریال", a.of(0), a.int(1), a.int(2), a.of(3), Format())
            val next = r.next?.let {
                val c = it.context
                val context = mapOf("type" to out(c.type), "id" to out(c.id), "title" to out(c.title), "seasonIndex" to out(c.season), "episodeIndex" to out(c.episode))
                JsonObject(mapOf("ctx" to JsonObject(context), "sources" to out(it.sources), "label" to out(it.label)))
            }
            JsonObject(mapOf("sources" to out(r.sources), "episode" to out(r.episode), "next" to (next ?: JsonNull), "subtitle" to out(r.subtitle)))
        },
        "decodeSubtitle" to { a -> out(decodeSubtitle(bytes(a.text(0)))) },
        "linesFromText" to { a -> out(linesFromText(a.text(0), a.on(1))) },
        "parseSubtitles" to { a -> out(parseSubtitles(a.text(0))) },
        "cuesAt" to { a -> out(Cues(a.of(0)).at(a.of(1))) },
        "nextCueChange" to { a -> out(Cues(a.of(0)).nextChange(a.of(1))) },
        "hasBurntSubtitle" to { a -> out(hasBurntSubtitle(a.of(0))) },
        "isPersian" to { a -> out(a.of<SubtitleTrack>(0).isPersian) },
        "trackLabel" to { a -> out(a.of<SubtitleTrack>(0).title) },
        "pickTrack" to { a -> out(pickTrack(a.of(0), a.text(1), a.textOrNull(2))?.id) },
        "subtitleLink" to { a -> out(subtitleLink(a.text(0))) },
        "withoutDeadLink" to { a -> out(a.of<SubtitleChoice>(0).withoutDeadLink(a.textOrNull(1))) },
        "planSidecar" to { a -> out(planSidecar(a.of(0), a.on(1), a.on(2), a.on(3), a.on(4), a.of(5), a.textOrNull(6))) },
        "sidecarNames" to { a -> out(sidecarNames(a.text(0))) },
        "subtitleKey" to { a -> out(subtitleKey(a.of(0), a.of(1), a.of(2))) },
        "stepLift" to { a -> out(stepLift(a.int(0), a.int(1))) },
        "lift" to { a -> out(a.format().lift(a.int(1))) },
        "liftBy" to { a -> out(liftBy(a.int(0), a.int(1))) },
        "readMkv" to { a -> readMkv(bytes(a.text(0)), a.of(1)) },
    )

    private val updateRules: Map<String, (Args) -> JsonElement> = mapOf(
        "parseVersion" to { a -> out(parseVersion(a.textOrNull(0))) },
        "compareVersions" to { a -> out(compareVersions(a.textOrNull(0), a.textOrNull(1))) },
        "findUpdate" to { a -> out(findUpdate(a.of(0), a.text(1))) },
        "pickAsset" to { a -> out(pickAsset(a.of(0), a.on(1))) },
        "hasOwnFile" to { a -> out(hasOwnFile(a.of(0), a.on(1))) },
        "parseFeed" to { a -> out(parseFeed(a[0])) },
        "noticesFor" to { a -> out(noticesFor(a.of(0), a.on(1), a.text(2), a[3].jsonPrimitive.long).map { it.id }) },
        "offerUpdate" to { a -> out(offerUpdate(a.of(0), a.of(1), a.text(2), a.on(3))) },
        "updateToShow" to { a ->
            val release = a.textOrNull(0)?.let { Release(it, it, "", "", "", prerelease = false, draft = false, emptyList()) }
            out(updateToShow(release?.let { SentRelease(it, a.on(1)) }, a.textOrNull(2), a.textOrNull(3), a.textOrNull(4), a.on(5)))
        },
        "diffEpisodes" to { a ->
            val (fresh, next) = diffEpisodes(a.of(0), a.of<List<List<Long>>>(1).associate { (id, count) -> id to count.toInt() })
            JsonObject(mapOf("fresh" to out(fresh), "next" to out(next)))
        },
        "pickSeries" to { a -> out(pickSeries(a.of<List<List<Long>>>(0).associate { (id, time) -> id to time }, a.of(1))) },
        "isAppPage" to { a -> out(isAppPage(a.text(0))) },
        "cleanNotes" to { a -> out(cleanNotes(a.text(0))) },
    )

    private val startRules: Map<String, (Args) -> JsonElement> = mapOf(
        "statusFor" to { a -> out(statusFor(a.on(0), a.of(1))) },
        "isCutOff" to { a -> out(isCutOff(a.on(0), a.of(1))) },
        "shouldProbe" to { a -> out(shouldProbe(a.of(0), a.of(1), a.of(2))) },
        "looksForUpdate" to { a -> out(looksForUpdate(a.of(0), a.of(1), a.on(2), a.of(3), a.of(4), a.of(5))) },
        "waitsForUpdate" to { a -> out(waitsForUpdate(a.of(0), a.of(1), a.on(2))) },
        "startSteps" to { a -> out(startSteps(a.of(0), a.of(1), a.of(2), a.text(3))) },
    )

    private fun check(name: String) {
        val text = javaClass.getResource("/golden/$name.json")!!.readText()
        val cases = json.parseToJsonElement(text).jsonArray.map { it.jsonObject }
        assertTrue("$name is empty", cases.size > 5)
        val wrong = cases.mapNotNull { case ->
            val fn = case.getValue("fn").jsonPrimitive.content
            val rule = rules[fn] ?: updateRules[fn] ?: startRules[fn] ?: storeRules[fn] ?: layoutRules[fn] ?: playerRules[fn] ?: return@mapNotNull "$fn: not in the Kotlin app"
            val expected = plain(case.getValue("out"))
            val got = runCatching { plain(rule(Args(json, case.getValue("args").jsonArray))) }.getOrElse { "threw $it" }
            if (got == expected) null else "$fn(${case["args"].toString().take(200)})\n    expected $expected\n    got      $got"
        }
        assertEquals("${wrong.size} of ${cases.size} differ:\n${wrong.take(12).joinToString("\n")}\n", 0, wrong.size)
    }

    @Test fun catalogue() = check("catalogue")
    @Test fun servers() = check("servers")
    @Test fun format() = check("format")
    @Test fun seasons() = check("seasons")
    @Test fun search() = check("search")
    @Test fun filters() = check("filters")
    @Test fun library() = check("library")
    @Test fun settings() = check("settings")
    @Test fun updates() = check("updates")
    @Test fun start() = check("start")
    @Test fun description() = check("description")
    @Test fun layout() = check("layout")
    @Test fun titles() = check("titles")
    @Test fun player() = check("player")
    @Test fun subtitles() = check("subtitles")
}
