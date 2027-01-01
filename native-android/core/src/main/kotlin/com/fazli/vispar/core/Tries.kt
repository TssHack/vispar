package com.fazli.vispar.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

private class Try {
    lateinit var job: Job
    var connected = false
    var running = true
}

/** One of `connected`, `value` and `error` is there. */
private class News<T>(val of: Try, val connected: Boolean? = null, val value: T? = null, val error: Exception? = null)

/**
 * For networks that swallow single connections without a word, while the next one works. A try tells when it gets
 * a connection and when it loses it. As long as none has one, another try starts beside the others every `everyMs`,
 * up to `most`. Once one is connected the others are given up, so that a server that is only slow is asked once.
 * The first answer counts, and a failure when no other try is left. `drop`: what to do with an answer that came too late.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun <T : Any> tryBeside(most: Int, everyMs: Long, drop: (T) -> Unit, attempt: suspend (connected: (Boolean) -> Unit) -> T): T = coroutineScope {
    val news = Channel<News<T>>(Channel.UNLIMITED) { it.value?.let(drop) }
    val tries = ArrayList<Try>()
    fun start() {
        val one = Try()
        tries += one
        one.job = launch {
            val end: News<T> = try {
                // Told from any thread.
                News(one, value = attempt { news.trySend(News(one, connected = it)) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                News(one, error = e)
            }
            news.send(end)
        }
    }
    start()
    try {
        var answer: T? = null
        while (answer == null) {
            val heard = if (tries.size == most || tries.any { it.running && it.connected }) news.receive() else select<News<T>?> {
                news.onReceive { it }
                onTimeout(everyMs) { null }
            }
            if (heard == null) {
                start()
                continue
            }
            val one = heard.of
            // Given up before it could say this.
            if (!one.running && heard.value == null) continue
            if (heard.connected != null) {
                one.connected = heard.connected
                if (heard.connected) tries.filter { it.running && !it.connected }.forEach {
                    it.running = false
                    it.job.cancel()
                }
            }
            if (heard.error != null) {
                one.running = false
                if (tries.none { it.running }) throw heard.error
            }
            answer = heard.value
        }
        answer
    } finally {
        coroutineContext.cancelChildren()
        news.cancel()
    }
}
