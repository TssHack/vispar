package com.fazli.vispar.data

import com.fazli.vispar.core.ContentType
import com.fazli.vispar.core.Endpoint
import com.fazli.vispar.core.Poster
import com.fazli.vispar.core.Rotation
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.parsePosters
import com.fazli.vispar.core.playablePosters
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** `status` is the answer's code, or null when there was no answer. */
class CatalogueError(message: String, val status: Int? = null) : Exception(message) {
    val timedOut get() = message == TIMEOUT

    companion object {
        const val TIMEOUT = "timeout"
    }
}

private const val TIMEOUT_MS = 30_000L

/** With another server to turn to, waiting the full time for a silent one only delays the viewer. */
private const val FIRST_TIMEOUT_MS = 6_000L

class Catalogue(client: OkHttpClient, endpoints: List<Endpoint>) {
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
        }

    /**
     * From the first server with a real answer: one can also say "200" to an error message. The public
     * server has already left out what cannot be played; an answer of the other one (`own`) is cleaned here.
     */
    private suspend fun <T> read(path: List<String>, valid: (JsonElement) -> Boolean, parse: (JsonElement, Boolean) -> T): T {
        val servers = rotation.order()
        servers.forEachIndexed { i, server ->
            val last = i == servers.lastIndex
            try {
                val text = get(server, path, if (server.key.isNotEmpty() && !last) FIRST_TIMEOUT_MS else TIMEOUT_MS)
                val result = withContext(Dispatchers.Default) {
                    val json = runCatching { StoreJson.parseToJsonElement(text) }.getOrNull()
                    if (json == null || !valid(json)) throw CatalogueError("invalid response")
                    parse(json, server.key.isNotEmpty())
                }
                rotation.worked(server)
                return result
            } catch (e: CancellationException) {
                throw e
            } catch (e: CatalogueError) {
                // A route it does not know says nothing about the rest of the server.
                if (e.status != 404) rotation.failed(server)
                if (last) throw e
            }
        }
        throw CatalogueError("network")
    }

    private suspend fun get(server: Endpoint, path: List<String>, timeoutMs: Long): String {
        val url = server.base.toHttpUrl().newBuilder().apply {
            path.forEach(::addPathSegment)
            if (server.key.isNotEmpty()) addPathSegment(server.key)
        }.build()
        val client = http.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build()
        val call = client.newCall(Request.Builder().url(url).header("Accept", "application/json").build())
        // Messages never carry the address: it holds the key.
        val response = call.await()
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

private fun IOException.asError() = CatalogueError(if (this is InterruptedIOException) CatalogueError.TIMEOUT else "network")

private suspend fun Call.await(): Response = suspendCancellableCoroutine { waiting ->
    waiting.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e.asError())
        override fun onResponse(call: Call, response: Response) = waiting.resume(response) { _, late, _ -> late.close() }
    })
}
