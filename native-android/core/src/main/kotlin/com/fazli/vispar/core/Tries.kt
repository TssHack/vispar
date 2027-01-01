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

/** What a try tells about its connection. HEARD: something has come from the other side. */
enum class Sign { CONNECTED, HEARD, LOST }

private class Try {
    lateinit var job: Job
    var connected = false
    var running = true
}

/** One of `sign`, `value` and `error` is there. */
private class News<T>(val of: Try, val sign: Sign? = null, val value: T? = null, val error: Exception? = null)

/**
 * For networks that swallow single connections without a word, while the next one works. Another try starts beside
 * the others when none has a connection for `connectMs`, or when nothing is heard for `silentMs` from one that is
 * connected; there are `most` at the most. Once one is connected, those that are not are given up. The first answer
 * counts, and a failure when no other try is left.
 * `attempt`: with `silent`, a connection that is shared with others is not to be trusted.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun <T : Any> tryBeside(most: Int, connectMs: Long, silentMs: Long, attempt: suspend (silent: Boolean, tell: (Sign) -> Unit) -> T): T = coroutineScope {
    val news = Channel<News<T>>(Channel.UNLIMITED)
    val tries = ArrayList<Try>()
    fun start(silent: Boolean) {
        val one = Try()
        tries += one
        one.job = launch {
            val end: News<T> = try {
                // Told from any thread.
                News(one, value = attempt(silent) { news.trySend(News(one, sign = it)) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                News(one, error = e)
            }
            news.send(end)
        }
    }
    start(silent = false)
    var answer: T? = null
    while (answer == null) {
        val connected = tries.any { it.running && it.connected }
        val heard = if (tries.size == most) news.receive() else select<News<T>?> {
            news.onReceive { it }
            onTimeout(if (connected) silentMs else connectMs) { null }
        }
        if (heard == null) {
            start(silent = connected)
            continue
        }
        val one = heard.of
        // Given up before it could say this.
        if (!one.running) continue
        when (heard.sign) {
            Sign.CONNECTED -> {
                one.connected = true
                tries.filter { it.running && !it.connected }.forEach {
                    it.running = false
                    it.job.cancel()
                }
            }
            Sign.LOST -> one.connected = false
            Sign.HEARD, null -> Unit
        }
        if (heard.error != null) {
            one.running = false
            if (tries.none { it.running }) throw heard.error
        }
        answer = heard.value
    }
    coroutineContext.cancelChildren()
    answer
}
