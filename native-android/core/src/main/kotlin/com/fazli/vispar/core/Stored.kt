package com.fazli.vispar.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** The JSON of the store. Empty fields are left out, as in the Expo app, which reads it too. */
val StoreJson = Json {
    encodeDefaults = true
    explicitNulls = false
    ignoreUnknownKeys = true
}

/** Text by key. Both calls may fail. */
interface KeyValueStore {
    suspend fun get(key: String): String?
    suspend fun set(key: String, value: String)

    /** Runs work that takes a while with a long library, where it holds nobody up. */
    suspend fun <T> apart(run: () -> T): T = run()
}

private const val WRITE_DELAY_MS = 150L

/**
 * One value of the app that is kept across restarts.
 *
 * Nothing is written before the saved value was read. A change made earlier is applied on top of what was
 * saved, and when reading fails, changes stay in memory and the next one tries the read again: what is
 * stored may be fine, so it is left alone. Text that is not JSON is first copied to `<key>.damaged`.
 */
class Stored<T>(
    private val key: String,
    initial: T,
    private val store: KeyValueStore,
    private val scope: CoroutineScope,
    private val read: (JsonElement) -> T,
    /** Gets what was stored before, to keep fields that this version does not know. */
    private val write: (T, JsonElement?) -> JsonElement,
) {
    private val first = initial
    private val state = MutableStateFlow(initial)
    val value: StateFlow<T> = state.asStateFlow()

    private val lock = Any()
    private val io = Mutex()

    /** Changes made while the saved value is unknown, or null once it was read. */
    private var early: MutableList<(T) -> T>? = mutableListOf()
    private var stored: JsonElement? = null
    private var pending: Job? = null

    fun update(change: (T) -> T) {
        synchronized(lock) {
            state.value = change(state.value)
            early?.add(change)
            pending?.cancel()
            pending = scope.launch {
                delay(WRITE_DELAY_MS)
                save()
            }
        }
    }

    /** Reads the saved value unless that has been done. Returns whether it is known. */
    suspend fun load(): Boolean = io.withLock { loadLocked() }

    private suspend fun loadLocked(): Boolean {
        if (synchronized(lock) { early == null }) return true
        val text = try {
            store.get(key)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            return false
        }
        val json = text?.let { store.apart { runCatching { StoreJson.parseToJsonElement(it) }.getOrNull() } }
        if (text != null && json == null && !put("$key.damaged", text)) return false
        val saved = json?.let { store.apart { read(it) } } ?: first
        synchronized(lock) {
            state.value = early.orEmpty().fold(saved) { value, change -> change(value) }
            early = null
            stored = json
        }
        return true
    }

    private suspend fun put(key: String, text: String): Boolean = try {
        store.set(key, text)
        true
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    private suspend fun save() = io.withLock {
        if (!loadLocked()) return@withLock
        val now = state.value
        val (json, text) = store.apart { write(now, stored).let { it to it.toString() } }
        if (put(key, text)) stored = json
    }

    /** Writes a waiting change now, for when the app goes to the background. */
    suspend fun flush() {
        val waiting = synchronized(lock) { pending?.takeIf { it.isActive }.also { pending = null } } ?: return
        waiting.cancel()
        waiting.join()
        save()
    }
}
