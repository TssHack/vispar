package com.fazli.vispar.data

import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.tryBeside
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Connection
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** A connection that is not there by then gets another one beside it. */
private const val NEXT_TRY_MS = 3_000L
private const val TRIES = 4

/**
 * The answer to a question that changes nothing on the server, or null when none came in time. Only the time of the
 * whole call counts: OkHttp would give up on a slow server after 10 seconds.
 */
suspend fun OkHttpClient.answer(request: Request, timeoutMs: Long): Response? {
    val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    val patient = newBuilder()
        .connectTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
    // The client has the same limit, but a search for the address cannot be cut short, only left alone.
    return withTimeoutOrNull(timeoutMs) {
        tryBeside(TRIES, NEXT_TRY_MS, Response::closeElsewhere) { connected ->
            val listener = object : EventListener() {
                // Also one that is shared and was there before.
                override fun connectionAcquired(call: Call, connection: Connection) = connected(true)
                override fun connectionReleased(call: Call, connection: Connection) = connected(false)
            }
            // All tries together have the time of one.
            val left = (until - System.nanoTime()).coerceAtLeast(1_000_000)
            patient.callTimeout(left, TimeUnit.NANOSECONDS).eventListener(listener).build().newCall(request).await()
        }
    }
}

/** Closing an answer that was not read to its end talks to the server, which the main thread must not do. */
internal fun Response.closeElsewhere() = Dispatchers.IO.asExecutor().execute { runCatching { close() } }

/** JSON from an address that has nothing to do with the catalogue. Throws when there is no answer, or another one. */
suspend fun OkHttpClient.json(url: String, timeoutMs: Long, agent: String? = null): JsonElement {
    val request = Request.Builder().url(url).header("Accept", "application/json")
    if (agent != null) request.header("User-Agent", agent)
    val response = answer(request.build(), timeoutMs) ?: throw IOException("timeout")
    return withContext(Dispatchers.IO) {
        response.use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            StoreJson.parseToJsonElement(it.body.string())
        }
    }
}
