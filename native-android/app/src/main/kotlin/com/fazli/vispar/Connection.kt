package com.fazli.vispar

import com.fazli.vispar.core.Endpoint
import com.fazli.vispar.core.NetPhase
import com.fazli.vispar.core.NetStatus
import com.fazli.vispar.core.ServerAnswer
import com.fazli.vispar.core.isCutOff
import com.fazli.vispar.core.shouldProbe
import com.fazli.vispar.core.statusFor
import com.fazli.vispar.data.await
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Small addresses with an empty answer. Any one of them means that there is internet. */
private val PROBES = listOf("https://www.gstatic.com/generate_204", "https://cp.cloudflare.com/generate_204")
private const val PROBE_MS = 4500L
private const val SERVER_MS = 15_000L

/**
 * How long a slow server may still answer after the probes found nothing, before the start screen says
 * "offline" and offers its buttons. The question stays open behind that page.
 */
private const val OFFLINE_AFTER_MS = 4500L

/** While something is wrong. */
private const val AGAIN_MS = 8000L

/** `at`: when the last check ended or moved on. */
data class NetState(
    val status: NetStatus = NetStatus.CHECKING,
    val phase: NetPhase = NetPhase.INTERNET,
    val at: Long = 0,
    /** For the strip above the pages. */
    val cutOff: Boolean = false,
)

/** Whether the internet and the catalogue can be reached. Used on the main thread. */
class Connection(private val scope: CoroutineScope, private val http: OkHttpClient, private val endpoints: List<Endpoint>) {
    private val state = MutableStateFlow(NetState())
    val value = state.asStateFlow()

    private var running: Job? = null
    /** What the probes of the running check found; null while they are out. */
    private var internet: Boolean? = null
    private var giveUp: Job? = null
    private var reportedAt = 0L

    private fun set(status: NetStatus, phase: NetPhase = NetPhase.DONE) {
        state.value = NetState(status, phase, System.currentTimeMillis(), isCutOff(state.value.cutOff, status))
    }

    /** Shows how far the running check has come, when its progress is on the screen. */
    private fun showProgress() {
        giveUp?.cancel()
        set(NetStatus.CHECKING, if (internet == true) NetPhase.SERVER else NetPhase.INTERNET)
        if (internet == false) {
            giveUp = scope.launch {
                delay(OFFLINE_AFTER_MS)
                if (state.value.status == NetStatus.CHECKING) set(NetStatus.OFFLINE)
            }
        }
    }

    /**
     * Asks the probes and the servers at the same time, once for everybody who asks meanwhile. A `quiet` check
     * leaves the last result on the screen until it has a new one, so that the page that says what is wrong does
     * not come and go while the app keeps trying.
     */
    fun check(quiet: Boolean = false) {
        val busy = running?.isActive == true
        if (!busy) internet = null
        if (!quiet && state.value.status != NetStatus.ONLINE) showProgress()
        if (busy) return
        running = scope.launch {
            val probes = async {
                bestOf(listOf(true, false), PROBES.map { { code(it, PROBE_MS) != null } }).also {
                    internet = it
                    if (state.value.status == NetStatus.CHECKING) showProgress()
                }
            }
            val server = bestOf(listOf(ServerAnswer.UP, ServerAnswer.DOWN, ServerAnswer.SILENT), endpoints.map { { ask(it) } })
            val status = statusFor(server == ServerAnswer.UP || probes.await(), server)
            probes.cancel()
            giveUp?.cancel()
            set(status)
        }
    }

    /** Asks for as long as the viewer sees the app: at once, and again and again while something is wrong. */
    suspend fun watch() {
        while (true) {
            check(quiet = true)
            do delay(AGAIN_MS) while (state.value.status == NetStatus.ONLINE || state.value.status == NetStatus.CHECKING)
        }
    }

    /** A request failed in a way that looks like a lost connection. One server that fails does not prove it. */
    fun report() {
        val now = System.currentTimeMillis()
        if (!shouldProbe(state.value.status, now, reportedAt)) return
        reportedAt = now
        check()
    }

    /**
     * A tiny address instead of a page of the catalogue, so that a slow connection does not count as a broken
     * one. Any answer below 500 proves that the server is up: one that does not know the address says 404.
     */
    private suspend fun ask(server: Endpoint): ServerAnswer {
        val code = code("${server.base}/health", SERVER_MS) ?: return ServerAnswer.SILENT
        return if (code < 500) ServerAnswer.UP else ServerAnswer.DOWN
    }

    /** The code of the answer, or null without one in time: a search for the address cannot be cut short, only left alone. */
    private suspend fun code(url: String, ms: Long): Int? = withTimeoutOrNull(ms) {
        val client = http.newBuilder()
            .connectTimeout(0, TimeUnit.MILLISECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .callTimeout(ms, TimeUnit.MILLISECONDS)
            .build()
        try {
            val response = client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).await()
            // Closing it may read from the network.
            withContext(NonCancellable + Dispatchers.IO) { response.use { it.code } }
        } catch (_: IOException) {
            null
        }
    }
}

/** The best answer, with `order` listing them best first. Does not wait for the others once it has the very best. */
private suspend fun <T> bestOf(order: List<T>, checks: List<suspend () -> T>): T = coroutineScope {
    val answers = Channel<T>(Channel.UNLIMITED)
    checks.forEach { launch { answers.send(it()) } }
    var best = order.last()
    for (n in checks.indices) {
        val answer = answers.receive()
        if (order.indexOf(answer) < order.indexOf(best)) best = answer
        if (best == order.first()) break
    }
    coroutineContext.cancelChildren()
    best
}
