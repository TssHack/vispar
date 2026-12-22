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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The TypeScript rules wrote these answers (tests/native-golden.test.ts). This copy has to give the same
 * ones. If a file changed, a rule changed there: change it here too.
 */
class GoldenTest {
    private val json = Json { encodeDefaults = true }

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
    )

    /** 8 and 8.0 are one number, as in JavaScript. */
    private fun plain(e: JsonElement): Any? = when (e) {
        is JsonNull -> null
        is JsonPrimitive -> if (e.isString) e.content else e.content.toBooleanStrictOrNull() ?: e.content.toDouble()
        is JsonArray -> e.map(::plain)
        is JsonObject -> e.mapValues { plain(it.value) }
    }

    private fun check(name: String) {
        val text = javaClass.getResource("/golden/$name.json")!!.readText()
        val cases = json.parseToJsonElement(text).jsonArray.map { it.jsonObject }
        assertTrue("$name is empty", cases.size > 5)
        val wrong = cases.mapNotNull { case ->
            val fn = case.getValue("fn").jsonPrimitive.content
            val rule = rules[fn] ?: return@mapNotNull "$fn: not in the Kotlin app"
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
}
