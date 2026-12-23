package com.fazli.vispar.data

import android.util.Log
import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Endpoint
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Rotation
import com.fazli.vispar.core.Season
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.parsePosters
import com.fazli.vispar.core.parseSearch
import com.fazli.vispar.core.parseSeasons
import com.fazli.vispar.core.playablePosters
import com.fazli.vispar.core.playableSeasons
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** `status` is the answer's code, or null when there was no answer. */
class CatalogueError(message: String, val status: Int? = null) : Exception(message) {
    val timedOut get() = message == TIMEOUT
    /** Nobody answered. */
    val unreachable get() = timedOut || message == NETWORK

    companion object {
        const val TIMEOUT = "timeout"
        const val NETWORK = "network"
    }
}

private const val TIMEOUT_MS = 30_000L

/** With another server to turn to, waiting the full time for a silent one only delays the viewer. */
private const val FIRST_TIMEOUT_MS = 6_000L

/** `onUnreachable`: no server could be reached for something the viewer waits for. */
class Catalogue(client: OkHttpClient, endpoints: List<Endpoint>, private val onUnreachable: () -> Unit) {
    /** Only the time of the whole call counts: OkHttp would give up on a slow server after 10 seconds. */
    private val http = client.newBuilder()
        .connectTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val rotation = Rotation(endpoints)

    suspend fun page(type: ContentType, page: Int): List<Poster> =
        // The catalogue is never empty, so an empty first page is a fault. A later one ends the list.
        read(listOf(type.key, "by", "filtres", "0", "created", "$page"), { it is JsonArray && (page > 0 || it.isNotEmpty()) }) { json, own ->
            parsePosters(json, type).let { if (own) playablePosters(it) else it }
        }.also(::remember)

    /** `extra`: only a helpful guess, so it is cut short and says nothing about a server. */
    suspend fun search(text: String, extra: Boolean = false): List<Poster> {
        val words = text.trim()
        if (words.isEmpty()) return emptyList()
        // These two addresses end with a slash.
        return read(listOf("search", words), { it is JsonArray || (it as? JsonObject)?.get("posters") is JsonArray }, slash = true, extra) { json, own ->
            parseSearch(json).let { if (own) playablePosters(it) else it }
        }.also(::remember)
    }

    suspend fun seasons(series: Long): List<Season> = read(listOf("season", "by", "serie", "$series"), { it is JsonArray }, slash = true) { json, own ->
        parseSeasons(json).let { if (own) playableSeasons(it) else it }
    }

    /** Every title that was read, by its number: the server cannot be asked for one. Used on the main thread only. */
    private val titles = LinkedHashMap<Pair<ContentType, Long>, Poster>()
    val known: Collection<Poster> get() = titles.values
    fun known(type: ContentType, id: Long): Poster? = titles[type to id]

    private fun remember(posters: List<Poster>) = posters.forEach { titles[it.type to it.id] = it }

    /**
     * From the first server with a real answer: one can also say "200" to an error message. The public
     * server has already left out what cannot be played; an answer of the other one (`own`) is cleaned here.
     */
    private suspend fun <T> read(path: List<String>, valid: (JsonElement) -> Boolean, slash: Boolean = false, extra: Boolean = false, parse: (JsonElement, Boolean) -> T): T {
        val servers = rotation.order()
        servers.forEachIndexed { i, server ->
            val last = i == servers.lastIndex
            try {
                val text = get(server, path, slash, if (server.key.isNotEmpty() && !last) FIRST_TIMEOUT_MS else TIMEOUT_MS)
                val result = withContext(Dispatchers.Default) {
                    val json = runCatching { StoreJson.parseToJsonElement(text) }.getOrNull()
                    if (json == null || !valid(json)) throw CatalogueError("invalid response")
                    parse(json, server.key.isNotEmpty())
                }
                if (!extra) rotation.worked(server)
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (e: CatalogueError) {
                // A route it does not know says nothing about the rest of the server.
                if (e.status != 404 && !extra) rotation.failed(server)
                if (last && !extra && e.unreachable) onUnreachable()
                if (last) throw e
            } catch (e: RuntimeException) {
                // An answer nobody has thought of. The page then offers another try instead of waiting for ever.
                Log.e("Vispar", "unexpected answer", e)
                if (!extra) rotation.failed(server)
                if (last) throw CatalogueError("invalid response")
            }
        }
        throw CatalogueError(CatalogueError.NETWORK)
    }

    private suspend fun get(server: Endpoint, path: List<String>, slash: Boolean, timeoutMs: Long): String {
        val url = server.base.toHttpUrl().newBuilder().apply {
            path.forEach(::addPathSegment)
            if (server.key.isNotEmpty()) addPathSegment(server.key)
            if (slash) addPathSegment("")
        }.build()
        val client = http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        val call = client.newCall(Request.Builder().url(url).header("Accept", "application/json").build())
        // Messages never carry the address: it holds the key.
        val response = try {
            // The client has the same limit, but it cannot cut a search for the address short.
            withTimeoutOrNull(timeoutMs) { call.await() } ?: throw CatalogueError(CatalogueError.TIMEOUT)
        } catch (e: IOException) {
            throw e.asError()
        }
        // Closing it may read from the network too.
        return withContext(Dispatchers.IO) {
            response.use {
                if (!it.isSuccessful) throw CatalogueError("HTTP ${it.code}", it.code)
                try {
                    it.body.string()
                } catch (e: IOException) {
                    throw e.asError()
                }
            }
        }
    }
}

private fun IOException.asError() = CatalogueError(if (this is InterruptedIOException) CatalogueError.TIMEOUT else CatalogueError.NETWORK)

internal suspend fun Call.await(): Response = suspendCancellableCoroutine { waiting ->
    waiting.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)
        override fun onResponse(call: Call, response: Response) = waiting.resume(response) { _, late, _ -> late.close() }
    })
}
