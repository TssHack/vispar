package com.fazli.vispar.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

private const val VERSION = 1
private const val MAX_CHARS = 5_000_000
private const val MAX_ENTRIES = 300

enum class BackupProblem(val key: String) {
    EMPTY("empty"),
    TOO_LARGE("too-large"),
    NOT_JSON("not-json"),
    NOT_BACKUP("not-backup"),
    VERSION("version"),
}

sealed interface BackupResult {
    data class Read(val library: Library) : BackupResult
    data class Failed(val problem: BackupProblem) : BackupResult
}

data class Merged(val library: Library, val addedFavorites: Int, val addedProgress: Int, val updatedProgress: Int)

private fun JsonElement?.string(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content
private fun JsonElement?.finite(): Double? = (this as? JsonPrimitive)?.takeIf { !it.isString }?.content?.toDoubleOrNull()?.takeIf { it.isFinite() }

/**
 * Only the fields that are known, and never the files: a backup is text from anywhere, and those are
 * addresses the player would open.
 */
private fun cleanPoster(e: JsonElement?): SavedPoster? {
    val o = e as? JsonObject ?: return null
    val id = o["id"].finite() ?: return null
    val type = o["type"].string()?.let(ContentType::of) ?: return null
    val title = o["title"].string()?.takeIf { it.isNotEmpty() } ?: return null
    val genres = (o["genres"] as? JsonArray).orEmpty().take(12).mapNotNull { g ->
        val genre = g as? JsonObject
        val genreId = genre?.get("id").finite()
        val name = genre?.get("title").string()
        if (genreId == null || name.isNullOrEmpty()) null else Genre(genreId.toLong(), name)
    }
    return SavedPoster(
        id.toLong(), type, title, o["image"].string().orEmpty(), o["cover"].string().orEmpty(), o["year"].finite()?.toInt() ?: 0, o["imdb"].finite() ?: 0.0, genres,
        description = o["description"].string(), rating = o["rating"].finite(),
    )
}

private fun cleanEpisode(e: JsonElement?): EpisodeRef? {
    val o = e as? JsonObject ?: return null
    return EpisodeRef(
        o["seasonIndex"].finite()?.toInt() ?: return null,
        o["episodeIndex"].finite()?.toInt() ?: return null,
        o["episodeId"].finite()?.toLong() ?: return null,
        o["title"].string().orEmpty(),
    )
}

fun buildBackup(library: Library, now: Long): String = buildJsonObject {
    put("app", "vispar")
    put("kind", "library")
    put("version", VERSION)
    put("exportedAt", now)
    put("favorites", StoreJson.encodeToJsonElement(library.favorites))
    put("progress", StoreJson.encodeToJsonElement(library.progress))
}.toString()

fun parseBackup(text: String): BackupResult {
    val t = text.jsTrim()
    if (t.isEmpty()) return BackupResult.Failed(BackupProblem.EMPTY)
    if (t.length > MAX_CHARS) return BackupResult.Failed(BackupProblem.TOO_LARGE)
    val raw = runCatching { StoreJson.parseToJsonElement(t) }.getOrElse { return BackupResult.Failed(BackupProblem.NOT_JSON) }
    if (raw !is JsonObject || raw["app"].string() != "vispar" || raw["kind"].string() != "library") return BackupResult.Failed(BackupProblem.NOT_BACKUP)
    if (raw["version"].finite() != VERSION.toDouble()) return BackupResult.Failed(BackupProblem.VERSION)

    val favorites = raw["favorites"].items { f -> cleanPoster(f["poster"])?.let { Favorite(it, f["addedAt"].finite()?.toLong() ?: 0) } }
    val progress = LinkedHashMap<String, Progress>()
    (raw["progress"] as? JsonObject)?.forEach { (key, value) ->
        val v = value as? JsonObject ?: return@forEach
        val poster = cleanPoster(v["poster"]) ?: return@forEach
        val position = v["position"].finite() ?: return@forEach
        val duration = v["duration"].finite()?.takeIf { it > 0 } ?: return@forEach
        progress[key] = Progress(key, poster, cleanEpisode(v["episode"]), position, duration, v["updatedAt"].finite()?.toLong() ?: 0)
    }
    return BackupResult.Read(Library(favorites, progress))
}

/**
 * Both libraries together. Nothing here is lowered: the newer progress wins. The counts leave out what
 * the limit on the history drops again, so a restore never promises entries that are gone.
 */
fun mergeLibrary(current: Library, incoming: Library): Merged {
    val seen = current.favorites.map { it.poster.type to it.poster.id }.toSet()
    val extra = incoming.favorites.filter { (it.poster.type to it.poster.id) !in seen }
    val progress = LinkedHashMap(current.progress)
    val added = mutableListOf<String>()
    val updated = mutableListOf<String>()
    for ((key, p) in incoming.progress) {
        val mine = progress[key]
        if (mine != null && p.updatedAt <= mine.updatedAt) continue
        (if (mine != null) updated else added) += key
        progress[key] = p
    }
    if (progress.size > MAX_ENTRIES) progress.entries.sortedBy { it.value.updatedAt }.take(progress.size - MAX_ENTRIES).map { it.key }.forEach(progress::remove)
    return Merged(
        Library((current.favorites + extra).sortedByDescending { it.addedAt }, progress),
        extra.size,
        added.count { it in progress },
        updated.count { it in progress },
    )
}
