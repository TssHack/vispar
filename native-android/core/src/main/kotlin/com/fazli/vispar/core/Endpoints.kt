package com.fazli.vispar.core

import kotlinx.serialization.Serializable

/** A server that answers the catalogue routes. One with a key is asked with the key in the path. */
@Serializable
data class Endpoint(val base: String, val key: String)

private val HOST = Regex("^https?://([^/]+)", RegexOption.IGNORE_CASE)

private fun hostOf(base: String): String? = HOST.find(base)?.groupValues?.get(1)?.lower()

/**
 * Where a build reads the catalogue, in order: the public server; or a proxy of one's own, alone; or a
 * server with a key first and the public one in reserve. The public server adds its own key and must
 * never be sent one.
 */
fun endpointsFor(base: String?, key: String?, publicBase: String): List<Endpoint> {
    val shared = Endpoint(publicBase.jsTrim().trimEnd('/'), "")
    val own = Endpoint(base.orEmpty().jsTrim().trimEnd('/'), key.orEmpty().jsTrim())
    return when {
        own.base.isEmpty() || hostOf(own.base) == hostOf(shared.base) -> listOf(shared)
        own.key.isEmpty() -> listOf(own)
        else -> listOf(own, shared)
    }
}

private const val REST_MS = 3 * 60_000L
private const val MAX_REST_MS = 48 * 60_000L

/** Remembers which servers failed lately, so that one that is down does not slow every request. */
class Rotation(private val endpoints: List<Endpoint>, private val now: () -> Long = System::currentTimeMillis) {
    private class State(var until: Long = 0, var failures: Int = 0, var workedAt: Long = 0)

    private val state = endpoints.associateWith { State() }

    @Synchronized
    fun order(): List<Endpoint> {
        val at = now()
        val (resting, ready) = endpoints.partition { state.getValue(it).until > at }
        // When all of them failed, the one that worked last is the best guess.
        return ready + resting.sortedByDescending { state.getValue(it).workedAt }
    }

    @Synchronized
    fun failed(endpoint: Endpoint) {
        val s = state.getValue(endpoint)
        // Requests that were under way together fail together: that is one failure, not several.
        if (s.until > now()) return
        s.until = now() + minOf(REST_MS shl minOf(s.failures, 10), MAX_REST_MS)
        s.failures += 1
    }

    @Synchronized
    fun worked(endpoint: Endpoint) {
        state.getValue(endpoint).apply {
            until = 0
            failures = 0
            workedAt = now()
        }
    }
}
