package com.fazli.vispar.player

import com.fazli.vispar.core.Cue
import com.fazli.vispar.core.RangeRefused
import com.fazli.vispar.core.ReadRange
import com.fazli.vispar.core.decodeSubtitle
import com.fazli.vispar.core.parseSubtitles
import com.fazli.vispar.data.await
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** A film has a few thousand lines at most. */
private const val MAX_BYTES = 2L * 1024 * 1024

/** Reads subtitles from the servers of the films, which are often slow. */
class SubtitleFiles(http: OkHttpClient) {
    private val forFiles = http.newBuilder().callTimeout(8, TimeUnit.SECONDS).build()
    private val forRanges = http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()

    /** The lines of a file, or null. A subtitle that does not come must not disturb the film. */
    suspend fun load(url: String): List<Cue>? {
        val address = url.toHttpUrlOrNull() ?: return null
        return try {
            val response = forFiles.newCall(Request.Builder().url(address).build()).await()
            withContext(Dispatchers.IO) {
                response.use {
                    if (!it.isSuccessful) return@use null
                    val source = it.body.source()
                    // A link can lead to a film.
                    if (source.request(MAX_BYTES + 1)) null else parseSubtitles(decodeSubtitle(source.readByteArray())).ifEmpty { null }
                }
            }
        } catch (_: IOException) {
            null
        }
    }

    /** Parts of a film. A server that would send all of it is refused. */
    fun ranges(url: String): ReadRange = { first, last ->
        val address = url.toHttpUrlOrNull() ?: throw RangeRefused(0)
        val response = forRanges.newCall(Request.Builder().url(address).header("Range", "bytes=$first-$last").build()).await()
        withContext(Dispatchers.IO) {
            response.use {
                if (it.code != 206) {
                    // Closing it would first read on for a while, to use the connection again.
                    throw RangeRefused(it.code)
                }
                it.body.bytes()
            }
        }
    }
}
