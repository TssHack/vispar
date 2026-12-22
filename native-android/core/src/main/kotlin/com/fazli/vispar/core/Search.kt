package com.fazli.vispar.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

/** The catalogue is searched from this many letters on. */
const val MIN_SEARCH = 2

private const val MAX_FALLBACKS = 2
private const val LETTERS = "a-z0-9\\u0600-\\u06ff"
private val SPACES = Regex("[ \\t\\r\\n]+")
private val DIRECTION_MARKS = Regex("[\\u200e\\u200f]")
private val APOSTROPHES = Regex("['’‘]")
private val SLASHES = Regex("[/\\\\]+")
private val DIACRITICS = Regex("[\\u0300-\\u036f\\u064b-\\u065f\\u0670]")
private val NOT_LETTERS = Regex("[^$LETTERS]+")
private val LATIN_ANY = Regex("[a-zA-Z]")
private val LATIN_WORD = Regex("[a-zA-Z]+")
private val WORD_ONLY = Regex("[a-zA-Z\\u0600-\\u06ff]+")
private val GLUED = Regex("[a-zA-Z0-9]+")
private val PUNCTUATION = Regex("[:.,!]+")
private val AND_WORD = Regex("(?<![A-Za-z0-9_])and(?![A-Za-z0-9_])", RegexOption.IGNORE_CASE)
private val AND_SIGN = Regex("[$WS]*&[$WS]*")
private val SEQUEL = Regex("(.+?)[$WS]+([0-9]{1,4})")
private val TRAILING_YEAR = Regex("(.+?)[$WS]+((?:19|20)[0-9]{2})")
private val TRAILING_NUMBER = Regex("(.+?)[$WS]+([0-9]{1,2})")

private fun unifyLetters(s: String) = s.replace('ي', 'ی').replace('ك', 'ک')

private fun asciiDigits(s: String) = s.map {
    when (it) {
        in '۰'..'۹' -> '0' + (it - '۰')
        in '٠'..'٩' -> '0' + (it - '٠')
        else -> it
    }
}.joinToString("")

/**
 * What is sent to the server for the text in the search box: Persian letters for the Arabic ones,
 * without apostrophes (they fail there), slashes (they break its address) and trailing question marks.
 */
fun cleanQuery(raw: String): String = unifyLetters(raw)
    .replace(DIRECTION_MARKS, " ")
    .replace(APOSTROPHES, "")
    .replace(SLASHES, " ")
    .trimEnd('?')
    .replace(SPACES, " ")
    .jsTrim()

private fun normalized(s: String): String =
    Normalizer.normalize(asciiDigits(unifyLetters(s)).replace("&", " and "), Normalizer.Form.NFD).replace(DIACRITICS, "").lower()

/** Without spaces, punctuation and marks, so "Hit Man", "Hitman" and "Hit-Man" are equal. */
fun compactText(s: String): String = normalized(s).replace(NOT_LETTERS, "")

fun normalizeWords(s: String): List<String> = normalized(s).split(NOT_LETTERS).filter { it.isNotEmpty() }

/** Whether the query starts at a word of the title: "spiderman" in "The Amazing Spider-Man 2", not "antman" in "The Elephant Man". */
fun startsAtWordBoundary(title: String, query: String): Boolean {
    val q = compactText(query)
    if (q.isEmpty()) return false
    val words = normalizeWords(title)
    return words.indices.any { i ->
        val joined = StringBuilder()
        var j = i
        while (j < words.size && joined.length < q.length) joined.append(words[j++])
        joined.startsWith(q)
    }
}

private fun allWordsMatch(title: List<String>, query: List<String>): Boolean =
    query.isNotEmpty() && title.isNotEmpty() && query.withIndex().all { (i, q) -> title.any { if (i == query.lastIndex) it.startsWith(q) else it == q } }

fun titleMatches(title: String, query: String): Boolean {
    val q = compactText(query)
    val t = compactText(title)
    if (q.isEmpty() || t.isEmpty()) return false
    if (t.startsWith(q)) return true
    val words = normalizeWords(query)
    return words.size >= 2 && allWordsMatch(normalizeWords(title), words) || startsAtWordBoundary(title, query)
}

/** `filterTitle`: keep only answers whose title matches, against noise from descriptions. */
@Serializable
data class FallbackPlan(val query: String, val filterTitle: Boolean = false)

/** Up to two more searches, for when the first answer is thin or misses the title. */
fun fallbackPlans(primary: String, results: List<Poster>): List<FallbackPlan> {
    val latin = LATIN_ANY.containsMatchIn(primary)
    val compact = compactText(primary)
    val titleHits = if (latin) results.count { titleMatches(it.title, primary) } else results.size
    val hasExact = latin && results.any { compactText(it.title) == compact }

    val out = mutableListOf<FallbackPlan>()
    val seen = mutableSetOf(primary.lower())
    fun add(query: String, filterTitle: Boolean = false) {
        val q = query.replace(SPACES, " ").jsTrim()
        if (q.length < MIN_SEARCH || q.lower() in seen || out.size >= MAX_FALLBACKS) return
        seen += q.lower()
        out += FallbackPlan(q, filterTitle)
    }
    fun isArticle(w: String) = w.lower() in setOf("the", "a", "an")
    fun isLone(w: String) = w.lower() in setOf("i", "a")

    // Persian half-space.
    if ('\u200c' in primary && results.size < 3) add(primary.replace(Regex("\\u200c+"), " "))
    // Punctuation is stored now with, now without.
    if (PUNCTUATION.containsMatchIn(primary) && titleHits < 2) add(primary.replace(PUNCTUATION, " "))
    if (titleHits == 0) {
        if (AND_WORD.containsMatchIn(primary)) add(primary.replace(AND_WORD, "&"))
        if ('&' in primary) add(primary.replace(AND_SIGN, " and "))
    }
    if ('-' in primary && titleHits < 3) {
        add(primary.replace(Regex("-+"), " "), latin)
        val parts = primary.split(Regex("-+")).filter { it.isNotEmpty() }
        if (parts.size == 2) add(parts.joinToString(""), latin)
    }
    // Two words: "hit man" is also "hitman" and "hit-man".
    val spaced = primary.split(' ').filter { it.isNotEmpty() }
    if (spaced.size == 2 && spaced.all { WORD_ONLY.matches(it) } && !isArticle(spaced[0]) && (if (latin) titleHits < 3 else results.isEmpty())) {
        val joined = spaced.joinToString("")
        if (joined.length <= 24) add(joined, latin)
        if (spaced.all { LATIN_WORD.matches(it) } && !isLone(spaced[0])) add("${spaced[0]}-${spaced[1]}", true)
    }
    // One glued word: "spiderman".
    if (GLUED.matches(primary) && primary.length >= 4 && (titleHits == 0 || titleHits < 2 && !hasExact)) {
        splitCompound(primary)?.let { split ->
            add(split, true)
            val parts = split.split(' ')
            if (parts.size == 2 && !isLone(parts[0]) && parts.all { LATIN_WORD.matches(it) }) add("${parts[0]}-${parts[1]}", true)
        }
    }
    // A sequel number or a year at the end.
    if (titleHits == 0) SEQUEL.matchEntire(primary)?.groupValues?.get(1)?.jsTrim()?.takeIf { it.length >= 3 }?.let { add(it) }
    return out
}

/** Titles already in memory that match, for short names that the server's limit of 20 cuts off. */
fun matchCached(known: List<Poster>, rawQuery: String): List<Poster> {
    val cleaned = cleanQuery(rawQuery)
    val q = compactText(cleaned)
    if (q.length < MIN_SEARCH) return emptyList()
    return known.filter { p ->
        val t = compactText(p.title)
        t.isNotEmpty() && if (q.length <= 2) t == q else startsAtWordBoundary(p.title, cleaned)
    }
}

private fun titleScore(title: String, query: String, compact: String, words: List<String>): Double {
    val t = compactText(title)
    return when {
        t.isEmpty() || compact.isEmpty() -> 0.0
        t == compact -> 60.0
        t == "the$compact" -> 55.0
        t.startsWith(compact) -> 50.0
        startsAtWordBoundary(title, query) -> 40.0
        words.size >= 2 && allWordsMatch(normalizeWords(title), words) -> 35.0
        compact in t -> 25.0
        else -> 0.0
    }
}

/** Each title once, title matches before description matches, honouring a year or number at the end. */
fun rankResults(items: List<Poster>, rawQuery: String): List<Poster> {
    val unique = items.distinctBy { it.type to it.id }
    val cleaned = cleanQuery(rawQuery)
    val compact = compactText(cleaned)
    if (compact.isEmpty()) return unique
    val words = normalizeWords(cleaned)
    val year = TRAILING_YEAR.matchEntire(cleaned)
    val number = if (year == null) TRAILING_NUMBER.matchEntire(cleaned) else null
    val base = (year ?: number)?.groupValues?.get(1)?.jsTrim().orEmpty()
    val baseCompact = compactText(base)
    val baseWords = normalizeWords(base)

    fun score(p: Poster): Double {
        var score = titleScore(p.title, cleaned, compact, words)
        if (baseCompact.isNotEmpty()) {
            val baseScore = titleScore(p.title, base, baseCompact, baseWords)
            if (baseScore > 0) {
                var boosted = baseScore * 0.7
                if (year != null && p.year == year.groupValues[2].toInt()) boosted += 30
                if (number != null && number.groupValues[2] in normalizeWords(p.title)) boosted += 30
                score = maxOf(score, boosted)
            }
        }
        return if (score == 0.0 && compact in compactText(p.description)) 15.0 else score
    }
    return unique.map { it to score(it) }.sortedByDescending { it.second }.map { it.first }
}
