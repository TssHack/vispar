package com.fazli.vispar.core

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

private class End<T>(val value: T?, val error: Exception?, val through: Boolean)

/**
 * For networks that swallow single connections without a word, while the next one works. A try says `through` once
 * it has a connection. As long as none has, another one starts beside the others every `everyMs`, up to `most`. The
 * first answer counts. A failure counts when that try had a connection, or when no other try is left.
 * `drop`: what to do with an answer that came too late.
 */
@OptIn(ExperimentalCoroutinesApi::class)
suspend fun <T : Any> tryBeside(most: Int, everyMs: Long, drop: (T) -> Unit, attempt: suspend (through: () -> Unit) -> T): T = coroutineScope {
    val ends = Channel<End<T>>(Channel.UNLIMITED) { it.value?.let(drop) }
    val connected = CompletableDeferred<Unit>()
    var started = 0
    var running = 0
    fun start() {
        started++
        running++
        launch {
            val through = AtomicBoolean()
            val end: End<T> = try {
                End<T>(attempt {
                    through.set(true)
                    connected.complete(Unit)
                }, null, true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                End<T>(null, e, through.get())
            }
            ends.send(end)
        }
    }
    start()
    try {
        while (true) {
            val end = if (connected.isCompleted || started == most) ends.receive() else select<End<T>?> {
                ends.onReceive { it }
                connected.onAwait { null }
                onTimeout(everyMs) {
                    start()
                    null
                }
            }
            if (end == null) continue
            running--
            end.value?.let { return@coroutineScope it }
            if (end.through || running == 0) throw end.error!!
        }
        @Suppress("UNREACHABLE_CODE")
        error("never")
    } finally {
        coroutineContext.cancelChildren()
        ends.cancel()
    }
}
