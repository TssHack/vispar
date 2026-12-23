package com.fazli.vispar.data

import com.fazli.vispar.core.StoreJson
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.OkHttpClient
import okhttp3.Request

/** JSON from an address that has nothing to do with the catalogue. Throws when there is no answer, or another one. */
suspend fun OkHttpClient.json(url: String, timeoutMs: Long, agent: String? = null): JsonElement {
    val request = Request.Builder().url(url).header("Accept", "application/json")
    if (agent != null) request.header("User-Agent", agent)
    val client = newBuilder()
        // Only the time of the whole call counts.
        .connectTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
        .build()
    // A search for the address cannot be cut short, only left alone.
    val response = withTimeoutOrNull(timeoutMs) { client.newCall(request.build()).await() } ?: throw IOException("timeout")
    return withContext(Dispatchers.IO) {
        response.use {
            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
            StoreJson.parseToJsonElement(it.body.string())
        }
    }
}
