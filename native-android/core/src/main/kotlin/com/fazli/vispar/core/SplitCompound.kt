package com.fazli.vispar.core

/*
 * Splits one glued Latin word into likely words: "spiderman" is "spider man". Words come in tiers, so
 * that fewer and commoner words win and a normal word or a slip of the finger is left alone.
 */

private const val MAX_WORD = 20
private val ORDINAL_OR_UNIT = setOf("st", "nd", "rd", "th", "d", "k", "p", "s")
private val AFTER_LOWER = Regex("([a-z])([A-Z])")
private val AFTER_CAPITALS = Regex("([A-Z]+)([A-Z][a-z])")
private val LETTERS_THEN_DIGITS = Regex("([a-zA-Z]{2,})([0-9]+)")
private val DIGITS_THEN_LETTERS = Regex("([0-9]+)([a-zA-Z]{2,})")
private val LOWER_WORD = Regex("[a-z]+")

/** `split-words.txt` is written from `src/search/split.ts`: a cost, a tab, the words. */
private val WORD_COST: Map<String, Double> by lazy {
    val out = HashMap<String, Double>()
    listOf("i", "a", "x").forEach { out[it] = 3.5 }
    FallbackPlan::class.java.getResourceAsStream("/split-words.txt")!!.bufferedReader().useLines { lines ->
        lines.forEach { line ->
            val (cost, words) = line.split('\t')
            words.split(' ').forEach { out.putIfAbsent(it, cost.toDouble()) }
        }
    }
    out
}

private fun splitBoundaries(token: String): String? {
    val spaced = token
        .replace(AFTER_LOWER, "$1 $2")
        .replace(AFTER_CAPITALS, "$1 $2")
        .replace(LETTERS_THEN_DIGITS, "$1 $2")
        .replace(DIGITS_THEN_LETTERS) { if (it.groupValues[2].lower() in ORDINAL_OR_UNIT) it.value else "${it.groupValues[1]} ${it.groupValues[2]}" }
        .jsTrim()
    return if (' ' in spaced) spaced.lower() else null
}

private class Node(val cost: Double, val parts: List<String>, val knownMax: Int)

fun splitCompound(token: String): String? {
    val trimmed = token.jsTrim()
    if (' ' in trimmed || trimmed.length !in 4..32) return null
    splitBoundaries(trimmed)?.let { return it }
    val s = trimmed.lower()
    if (!LOWER_WORD.matches(s) || s in WORD_COST) return null

    val n = s.length
    // The best way to s[0, i) with known words only, and with one unknown name of three letters or more.
    val known = arrayOfNulls<Node>(n + 1)
    val withName = arrayOfNulls<Node>(n + 1)
    known[0] = Node(0.0, emptyList(), 0)
    fun put(table: Array<Node?>, i: Int, node: Node) {
        val current = table[i]
        if (current == null || node.cost < current.cost) table[i] = node
    }
    for (i in 0 until n) {
        for (table in arrayOf(known, withName)) {
            val state = table[i] ?: continue
            for (j in i + 1..minOf(n, i + MAX_WORD)) {
                val piece = s.substring(i, j)
                val cost = WORD_COST[piece]
                if (cost != null) {
                    put(table, j, Node(state.cost + cost, state.parts + piece, maxOf(state.knownMax, piece.length)))
                } else if (table === known && piece.length in 3 until n) {
                    put(withName, j, Node(state.cost + 7.2 + piece.length * 0.45, state.parts + piece, state.knownMax))
                }
            }
        }
    }
    known[n]?.takeIf { it.parts.size >= 2 }?.let { return it.parts.joinToString(" ") }
    // A real word of three letters must stand beside the name, or a slip like "incepton" would be split.
    return withName[n]?.takeIf { it.parts.size >= 2 && it.knownMax >= 3 }?.parts?.joinToString(" ")
}
