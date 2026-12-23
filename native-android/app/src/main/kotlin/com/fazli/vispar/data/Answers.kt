package com.fazli.vispar.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/** So many answers are kept for pages that are not on screen. */
private const val KEPT = 40

/** Something a page waits for. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    class Failed(val error: CatalogueError) : Load<Nothing>
    class Done<T>(val value: T, val at: Long) : Load<T>
}

/** Answers of the catalogue by key. `ready`: an answer that is there without asking, looked for whenever a page opens. */
class Answers<K, T>(private val scope: CoroutineScope, private val freshMs: Long = Long.MAX_VALUE, private val ready: (K) -> T? = { null }, private val read: suspend (K) -> T) {
    private val all = HashMap<K, MutableStateFlow<Load<T>>>()
    private val reading = HashMap<K, Job>()

    private val Load<T>.found get() = this is Load.Done && value != null

    /** For a page that opens: asks unless there is a fresh answer. An old one stays on screen meanwhile. */
    fun of(key: K): StateFlow<Load<T>> {
        if (all.size > KEPT) all.entries.removeAll { (other, state) -> other != key && other !in reading && state.subscriptionCount.value == 0 }
        val state = all.getOrPut(key) { MutableStateFlow(Load.Loading) }
        // The lists may have read it again since.
        ready(key)?.let { if ((state.value as? Load.Done)?.value != it) state.value = Load.Done(it, System.currentTimeMillis()) }
        val now = state.value
        if (now !is Load.Done || !now.found || System.currentTimeMillis() - now.at >= freshMs) load(key)
        return state
    }

    fun load(key: K) {
        val state = all.getOrPut(key) { MutableStateFlow(Load.Loading) }
        if (key in reading) return
        if (!state.value.found) state.value = Load.Loading
        // Known before it runs: it could end at once.
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                state.value = Load.Done(withRetry { read(key) }, System.currentTimeMillis())
            } catch (e: CatalogueError) {
                if (!state.value.found) state.value = Load.Failed(e)
            } finally {
                // Unless it was dropped, and asked again since.
                if (reading[key] === coroutineContext.job) reading -= key
            }
        }
        reading[key] = job
        job.start()
    }

    /** Nobody waits for this answer any more. What is there already stays. */
    fun drop(key: K) {
        val job = reading.remove(key) ?: return
        job.cancel()
        if (all[key]?.value !is Load.Done) all -= key
    }

    /** The connection works again: what failed is asked once more. */
    fun online() = all.filterValues { it.value is Load.Failed }.keys.forEach(::load)
}

/** Once more after a second. */
internal suspend fun <T> withRetry(run: suspend () -> T): T = try {
    run()
} catch (e: CancellationException) {
    throw e
} catch (_: CatalogueError) {
    delay(1000)
    run()
}
