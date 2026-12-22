package com.fazli.vispar.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Genre(val id: Long, val title: String)

@Serializable
data class Country(val id: Long, val title: String, val image: String)

@Serializable
data class Source(val id: Long, val quality: String, val type: String, val url: String)

@Serializable
enum class ContentType(val key: String) {
    @SerialName("movie")
    MOVIE("movie"),

    @SerialName("serie")
    SERIE("serie"),
    ;

    companion object {
        fun of(key: String): ContentType? = entries.find { it.key == key }
    }
}

/** Films, series and search results share one shape; series simply have no sources. */
@Serializable
data class Poster(
    val id: Long,
    val type: ContentType,
    val title: String,
    val description: String,
    val year: Int,
    val imdb: Double,
    val rating: Double,
    /** Null when the catalogue sends null, "null" or "N/A". */
    val duration: String?,
    val image: String,
    val cover: String,
    val genres: List<Genre>,
    val country: List<Country>,
    val sources: List<Source>,
)

@Serializable
data class Episode(
    val id: Long,
    val title: String,
    val description: String,
    val duration: String?,
    val image: String,
    val sources: List<Source>,
)

@Serializable
data class Season(val id: Long, val title: String, val episodes: List<Episode>)

@Serializable
data class ReleaseAsset(val name: String, val url: String, val size: Long)

@Serializable
data class Release(
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val publishedAt: String,
    val prerelease: Boolean,
    val draft: Boolean,
    val assets: List<ReleaseAsset>,
)
