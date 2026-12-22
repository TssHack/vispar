package com.fazli.vispar.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    private val reading = HashSet<K>()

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
        if (!reading.add(key)) return
        if (!state.value.found) state.value = Load.Loading
        scope.launch {
            try {
                state.value = Load.Done(withRetry { read(key) }, System.currentTimeMillis())
            } catch (e: CatalogueError) {
                if (!state.value.found) state.value = Load.Failed(e)
            } finally {
                reading -= key
            }
        }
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
