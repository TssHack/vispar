package com.fazli.vispar

import android.os.SystemClock
import com.fazli.vispar.core.NetStatus
import com.fazli.vispar.core.START_UPDATE_WAIT_MS
import com.fazli.vispar.core.UpdateCheck
import com.fazli.vispar.core.looksForUpdate
import com.fazli.vispar.core.waitsForUpdate
import com.fazli.vispar.ui.Icons
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The start screen shows for at least this long after the launch, so that it does not flash… */
private const val MIN_MS = 2000L

/** …and at least this long once it can be drawn. */
private const val MIN_VISIBLE_MS = 600L

/**
 * `over`: the app is open. A connection that is lost later only brings the strip above the pages: a page for the
 * whole screen would take the viewer's place away. `status`: what the start screen says until then.
 */
data class StartState(val over: Boolean = false, val status: NetStatus = NetStatus.CHECKING)

/** The way from the launch to the first page. */
class Start(private val app: VisparApp) {
    private var launchedAt = SystemClock.elapsedRealtime()
    private val state = MutableStateFlow(StartState())
    val value = state.asStateFlow()

    /** The intro was seen, and an update may show itself. */
    private val shown = MutableStateFlow(false)
    val introOver get() = shown.value
    private val waited = MutableStateFlow(false)
    private var begun = false
    private var lookedAt: Long? = null

    /** The app may have been running for a while without a page, looking for news. */
    fun opens() {
        if (!begun) launchedAt = SystemClock.elapsedRealtime()
    }

    /** The start screen can be drawn. */
    fun begin() {
        if (begun) return
        begun = true
        val passed = SystemClock.elapsedRealtime() - launchedAt
        val wait = maxOf(MIN_MS - passed, MIN_VISIBLE_MS)
        app.scope.launch {
            delay(wait)
            shown.value = true
            app.updates.show()
        }
        app.scope.launch {
            delay(maxOf(START_UPDATE_WAIT_MS - passed, wait))
            waited.value = true
        }
        app.scope.launch { app.connection.value.collect(::lookForUpdate) }
        app.scope.launch { followConnection() }
        app.scope.launch {
            combine(app.connection.value, app.updates.value, shown, waited) { net, update, shown, waited ->
                val waits = waitsForUpdate(net.status, update.status, waited)
                StartState(over = net.status == NetStatus.ONLINE && shown && !waits, if (shown && !waits) net.status else NetStatus.CHECKING)
            }.collect { if (!state.value.over) state.value = it }
        }
        app.connection.check()
    }

    private fun lookForUpdate(net: NetState) {
        val now = System.currentTimeMillis()
        // Somebody else was faster.
        if (lookedAt == null && app.updates.value.value.status == UpdateCheck.CHECKING) lookedAt = now
        if (!looksForUpdate(net.status, net.phase, lookedAt != null, app.updates.value.value.status, lookedAt ?: 0, now)) return
        lookedAt = now
        app.updates.check(silent = true)
    }

    /** What failed meanwhile is asked once more. */
    private suspend fun followConnection() {
        var down = false
        app.connection.value.map { it.status }.distinctUntilChanged().collect {
            // Without the server a version that was skipped is worth another look.
            app.updates.show()
            if (it == NetStatus.OFFLINE || it == NetStatus.SERVER) down = true
            if (it != NetStatus.ONLINE || !down) return@collect
            down = false
            app.toaster.show("اتصال برقرار شد", Icons.CHECK)
            app.askAgain()
        }
    }

    fun retry() {
        val offline = app.connection.value.value.status == NetStatus.OFFLINE
        app.connection.check()
        if (offline) return
        lookedAt = System.currentTimeMillis()
        app.updates.check(silent = true)
    }

    /** Without a connection: the library is there. */
    fun goOn() {
        state.value = state.value.copy(over = true)
    }
}
