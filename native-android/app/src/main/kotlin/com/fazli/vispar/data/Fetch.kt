package com.fazli.vispar.data

import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.tryBeside
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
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
    val patient = newBuilder()
        .connectTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
    // The client has the same limit, but a search for the address cannot be cut short, only left alone.
    return withTimeoutOrNull(timeoutMs) {
        tryBeside(TRIES, NEXT_TRY_MS, Response::close) { through ->
            val listener = object : EventListener() {
                override fun connectionAcquired(call: Call, connection: Connection) = through()
            }
            patient.eventListener(listener).build().newCall(request).await()
        }
    }
}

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
