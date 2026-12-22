package com.fazli.vispar.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/*
 * Reading the catalogue: missing text becomes "", missing numbers 0, and an item that cannot be read is
 * left out rather than failing the page.
 */

internal fun JsonElement?.text(): String = when {
    this !is JsonPrimitive || this is JsonNull -> ""
    isString -> content
    else -> content.toDoubleOrNull()?.let(::jsNumber) ?: ""
}

internal fun JsonElement?.number(): Double = when {
    this !is JsonPrimitive || this is JsonNull -> 0.0
    isString -> jsToNumber(content) ?: 0.0
    else -> content.toDoubleOrNull()?.takeIf { it.isFinite() } ?: 0.0
}

private fun JsonElement?.isTrue(): Boolean = this is JsonPrimitive && !isString && content == "true"

internal fun parseDuration(value: JsonElement?): String? {
    val text = value.text().jsTrim()
    return text.takeUnless { it.isEmpty() || it.lower() == "null" || it.uppercase(java.util.Locale.ROOT) == "N/A" }
}

internal fun <T : Any> JsonElement?.items(parse: (JsonObject) -> T?): List<T> =
    (this as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(parse) } ?: emptyList()

private fun genre(o: JsonObject) = Genre(o["id"].number().toLong(), o["title"].text())

private fun country(o: JsonObject) = Country(o["id"].number().toLong(), o["title"].text(), o["image"].text())

private fun source(o: JsonObject): Source? {
    val url = o["url"].text()
    return if (url.isEmpty()) null else Source(o["id"].number().toLong(), o["quality"].text(), o["type"].text(), url)
}

private fun poster(o: JsonObject, fallback: ContentType): Poster? {
    val id = o["id"].number().toLong()
    if (id == 0L) return null
    return Poster(
        id = id,
        type = ContentType.of(o["type"].text()) ?: fallback,
        title = o["title"].text(),
        description = o["description"].text(),
        year = o["year"].number().toInt(),
        imdb = o["imdb"].number(),
        rating = o["rating"].number(),
        duration = parseDuration(o["duration"]),
        image = o["image"].text(),
        cover = o["cover"].text(),
        genres = o["genres"].items(::genre),
        country = o["country"].items(::country),
        sources = o["sources"].items(::source),
    )
}

private fun episode(o: JsonObject) = Episode(
    id = o["id"].number().toLong(),
    title = o["title"].text(),
    description = o["description"].text(),
    duration = parseDuration(o["duration"]),
    image = o["image"].text(),
    sources = o["sources"].items(::source),
)

fun parsePosters(json: JsonElement, type: ContentType): List<Poster> = json.items { poster(it, type) }

fun parseSeasons(json: JsonElement): List<Season> = json.items { Season(it["id"].number().toLong(), it["title"].text(), it["episodes"].items(::episode)) }

/** Search results come as `{ posters: [...] }`; a bare list is read too. */
fun parseSearch(json: JsonElement): List<Poster> = parsePosters((json as? JsonObject)?.get("posters") ?: json, ContentType.MOVIE)

fun parseReleases(json: JsonElement): List<Release> = json.items { o ->
    val tag = o["tag_name"].text()
    if (tag.isEmpty()) return@items null
    Release(
        tagName = tag,
        name = o["name"].text().ifEmpty { tag },
        body = o["body"].text(),
        htmlUrl = o["html_url"].text(),
        publishedAt = o["published_at"].text(),
        prerelease = o["prerelease"].isTrue(),
        draft = o["draft"].isTrue(),
        assets = o["assets"].items { ReleaseAsset(it["name"].text(), it["browser_download_url"].text(), it["size"].number().toLong()) }
            .filter { it.name.isNotEmpty() && it.url.isNotEmpty() },
    )
}
