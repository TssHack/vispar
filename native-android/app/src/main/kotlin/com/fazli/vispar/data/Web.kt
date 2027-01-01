package com.fazli.vispar.data

import com.fazli.vispar.core.Sign
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.tryBeside
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonElement
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Connection
import okhttp3.ConnectionPool
import okhttp3.EventListener
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/** A connection that is not there by then gets another one beside it. */
private const val CONNECT_MS = 3_000L

/** So does one from which nothing comes for so long. */
private const val SILENT_MS = 5_000L
private const val TRIES = 4

/** An answer that was read to its end. */
class Reply(val code: Int, val text: String)

/**
 * Asks servers for texts. All questions to one server share a connection, and some networks let single connections
 * die without a word: then a new one is tried, and the next questions use it too. Used on the main thread.
 */
class Web(private val base: OkHttpClient) {
    /** Its connections are the ones to trust. */
    private var line = base.newBuilder()
        // Only the time of the whole call counts: OkHttp would give up on a slow server after 10 seconds.
        .connectTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    /**
     * The answer to a question that changes nothing on the server, or null when it did not come in time.
     * `text`: false leaves the text out.
     */
    suspend fun ask(request: Request, timeoutMs: Long, text: Boolean = true): Reply? {
        val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        // The client has the same limit, but a search for the address cannot be cut short, only left alone.
        return withTimeoutOrNull(timeoutMs) {
            var used = line
            tryBeside(TRIES, CONNECT_MS, SILENT_MS) { silent, tell ->
                // Another question may have found it out before.
                if (silent && line === used) line = line.newBuilder().connectionPool(ConnectionPool()).build()
                used = line
                val listener = object : EventListener() {
                    // Also one that is shared and was there before.
                    override fun connectionAcquired(call: Call, connection: Connection) = tell(Sign.CONNECTED)
                    override fun connectionReleased(call: Call, connection: Connection) = tell(Sign.LOST)
                }
                // All tries together have the time of one.
                val left = (until - System.nanoTime()).coerceAtLeast(1_000_000)
                used.newBuilder().callTimeout(left, TimeUnit.NANOSECONDS).eventListener(listener).build().newCall(request).reply(text) { tell(Sign.HEARD) }
            }
        }
    }

    /** JSON from an address that has nothing to do with the catalogue. Throws when there is no answer, or another one. */
    suspend fun json(url: String, timeoutMs: Long, agent: String? = null): JsonElement {
        val request = Request.Builder().url(url).header("Accept", "application/json")
        if (agent != null) request.header("User-Agent", agent)
        val reply = ask(request.build(), timeoutMs) ?: throw IOException("timeout")
        if (reply.code !in 200..299) throw IOException("HTTP ${reply.code}")
        return withContext(Dispatchers.Default) { StoreJson.parseToJsonElement(reply.text) }
    }

    /**
     * Closes the connections nobody uses, once the viewer is gone: after a while in a pocket they are dead without
     * anybody knowing.
     */
    suspend fun hangUp() {
        val pools = setOf(base.connectionPool, line.connectionPool)
        withContext(Dispatchers.IO) { pools.forEach { it.evictAll() } }
    }
}

/** Everything that talks to the network happens on the thread of the call, and giving up ends it there. */
private suspend fun Call.reply(text: Boolean, heard: () -> Unit): Reply = suspendCancellableCoroutine { waiting ->
    waiting.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) = waiting.resumeWithException(e)

        override fun onResponse(call: Call, response: Response) {
            heard()
            val reply = runCatching { response.use { Reply(it.code, if (text) it.read(heard) else "") } }
            waiting.resumeWith(reply)
        }
    })
}

private fun Response.read(heard: () -> Unit): String {
    val all = Buffer()
    val source = body.source()
    while (source.read(all, 16 * 1024) != -1L) heard()
    // In the letters that the server names.
    return all.readByteString().toResponseBody(body.contentType()).string()
}
