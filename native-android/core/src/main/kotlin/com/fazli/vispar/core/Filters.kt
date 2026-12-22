package com.fazli.vispar.core

import java.text.Collator
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class SortKey(val label: String) {
    @SerialName("newest")
    NEWEST("تازه‌ترین"),

    @SerialName("imdb")
    IMDB("بیشترین امتیاز IMDb"),

    @SerialName("yearDesc")
    YEAR_DESC("جدیدترین سال"),

    @SerialName("yearAsc")
    YEAR_ASC("قدیمی‌ترین سال"),

    @SerialName("title")
    TITLE("الفبایی"),
}

@Serializable
data class Filters(
    val genres: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    /** The first year of each: 2020 is 2020 to 2029. */
    val decades: List<Int> = emptyList(),
    val minImdb: Int = 0,
    /** Films only: has at least this resolution. */
    val quality: String? = null,
    val sort: SortKey = SortKey.NEWEST,
) {
    /** The number of active filters; sorting is not one. */
    val activeCount: Int
        get() = genres.size + countries.size + decades.size + (if (minImdb > 0) 1 else 0) + (if (quality != null) 1 else 0)
}

@Serializable
data class FilterOptions(val genres: List<String>, val countries: List<String>, val decades: List<Int>)

fun decadeOf(year: Int): Int = if (year > 0) year / 10 * 10 else 0

private fun matches(p: Poster, f: Filters): Boolean = when {
    f.genres.isNotEmpty() && p.genres.none { it.title in f.genres } -> false
    f.countries.isNotEmpty() && p.country.none { it.title in f.countries } -> false
    f.decades.isNotEmpty() && decadeOf(p.year) !in f.decades -> false
    f.minImdb > 0 && p.imdb < f.minImdb -> false
    // The files of a series are on its episodes.
    f.quality != null && p.type == ContentType.MOVIE -> p.sources.any { qualityRank(it.quality) >= f.quality.toInt() }
    else -> true
}

/** `items` arrive newest first, so "newest" keeps their order. */
fun applyFilters(items: List<Poster>, f: Filters): List<Poster> {
    val out = items.filter { matches(it, f) }
    return when (f.sort) {
        SortKey.NEWEST -> out
        SortKey.IMDB -> out.sortedByDescending { it.imdb }
        SortKey.YEAR_DESC -> out.sortedByDescending { it.year }
        SortKey.YEAR_ASC -> out.sortedBy { if (it.year == 0) 9999 else it.year }
        SortKey.TITLE -> Collator.getInstance(Locale("fa")).let { c -> out.sortedWith { a, b -> c.compare(a.title, b.title) } }
    }
}

/** The choices come from what has been loaded, the most common first. */
fun optionsFrom(items: List<Poster>): FilterOptions {
    fun byCount(titles: List<String>) = titles.filter { it.isNotEmpty() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    return FilterOptions(
        genres = byCount(items.flatMap { p -> p.genres.map { it.title } }),
        countries = byCount(items.flatMap { p -> p.country.map { it.title } }),
        decades = items.map { decadeOf(it.year) }.filter { it > 0 }.distinct().sortedDescending(),
    )
}
