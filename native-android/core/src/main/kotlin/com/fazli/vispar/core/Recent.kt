package com.fazli.vispar.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MAX_RECENT = 8
private val INVISIBLE = Regex("[\\u200c\\u200e\\u200f]")
private val RUN_OF_SPACE = Regex("[$WS]+")

/** ي and ی, ك and ک, and any run of spaces are the same search. */
fun normalizeSearch(q: String): String = q.replace(INVISIBLE, " ").replace('ي', 'ی').replace('ك', 'ک').replace(RUN_OF_SPACE, " ").jsTrim()

private fun key(q: String) = normalizeSearch(q).lower()

fun addRecent(list: List<String>, q: String): List<String> {
    val clean = normalizeSearch(q)
    return if (clean.length < 2) list else (listOf(clean) + list.filter { key(it) != key(clean) }).take(MAX_RECENT)
}

fun removeRecent(list: List<String>, q: String): List<String> = list.filter { key(it) != key(q) }

fun writeRecent(list: List<String>): JsonElement = JsonArray(list.map(::JsonPrimitive))

fun readRecent(json: JsonElement?): List<String> {
    val raw = json as? JsonArray ?: (json as? JsonObject)?.get("list") as? JsonArray ?: return emptyList()
    return raw.reversed().filterIsInstance<JsonPrimitive>().filter { it.isString }.fold(emptyList()) { list, q -> addRecent(list, q.content) }
}
