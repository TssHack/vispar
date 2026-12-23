package com.fazli.vispar

import com.fazli.vispar.core.KeyValueStore
import com.fazli.vispar.core.NetStatus
import com.fazli.vispar.core.Release
import com.fazli.vispar.core.ReleaseAsset
import com.fazli.vispar.core.SentRelease
import com.fazli.vispar.core.UpdateCheck
import com.fazli.vispar.core.offerUpdate
import com.fazli.vispar.core.parseReleases
import com.fazli.vispar.core.pickAsset
import com.fazli.vispar.core.updateToShow
import com.fazli.vispar.data.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

private const val RELEASES = "https://api.github.com/repos/tsshack/vispar/releases?per_page=10"
const val REPOSITORY = "https://github.com/tsshack/vispar"
private const val LAST_CHECK = "vispar.update.lastCheck"
private const val SKIPPED = "vispar.update.skipped"
private const val OFTEN = 12 * 60 * 60_000L

/** A check without an answer is not repeated each time the viewer comes back. */
private const val RETRY_GAP = 30 * 60_000L

/** With the answer of GitHub in hand, a slow one of the server is not worth more: it is used when it comes. */
private const val FEED_GRACE_MS = 1000L

/** The other way round: the server has an update, and GitHub gets this much longer to name a newer one. */
private const val GITHUB_GRACE_MS = 3000L

enum class Check { NONE, RUNNING, DONE, FAILED }

data class UpdateState(
    val check: Check = Check.NONE,
    val offer: SentRelease? = null,
    /** The download was opened. An update that is required can be left for now after that. */
    val tried: Boolean = false,
    /** The sheet is open. */
    val open: Boolean = false,
) {
    val status get() = when {
        check == Check.NONE -> UpdateCheck.IDLE
        check == Check.RUNNING -> UpdateCheck.CHECKING
        offer != null -> UpdateCheck.AVAILABLE
        check == Check.DONE -> UpdateCheck.UP_TO_DATE
        else -> UpdateCheck.ERROR
    }

    /** What there is to install, unless a check is running. */
    val ready get() = offer?.takeIf { check == Check.DONE || check == Check.FAILED }
}

/** Newer versions of the app, from the releases on GitHub and from the server. Used on the main thread. */
class Updates(private val app: VisparApp, private val storage: KeyValueStore) {
    private val state = MutableStateFlow(UpdateState())
    val value = state.asStateFlow()

    /** GitHub's last answer. A failed check keeps it. */
    private var github = emptyList<Release>()
    private var running: Job? = null
    /** Somebody asked for this check, and waits for the sheet. */
    private var wanted = false
    private var triedAt = 0L
    private var lastCheck = 0L
    private var skipped: String? = null
    private var dismissed: String? = null
    private var shown: String? = null
    private val loading: Job = app.scope.launch {
        lastCheck = runCatching { storage.get(LAST_CHECK) }.getOrNull()?.toDoubleOrNull()?.toLong() ?: 0
        skipped = runCatching { storage.get(SKIPPED) }.getOrNull()
    }

    init {
        app.scope.launch { app.notices.feed.collect { renew() } }
    }

    /** Worked out from the latest answers, never kept: an update that the server takes back is gone at once, from an open sheet too. */
    private fun renew() {
        val offer = offerUpdate(github, app.notices.feed.value.releases, BuildConfig.VERSION_NAME, app.isTv)
        state.update { if (it.offer?.release?.tagName == offer?.release?.tagName) it.copy(offer = offer) else it.copy(offer = offer, tried = false, open = it.open && offer != null) }
        show()
    }

    /** Nobody asked for it: once the intro is over the sheet comes by itself, unless this version was skipped or closed. */
    fun show() {
        if (!app.start.introOver) return
        val now = state.value
        // Taken back by the server: when it is sent again, it is news again.
        if (now.offer == null) shown = null
        shown = updateToShow(now.ready, skipped, dismissed, shown, app.connection.value.value.status == NetStatus.SERVER) ?: return
        open()
    }

    fun open() {
        state.update { it.copy(open = it.offer != null) }
        state.value.offer?.let { app.notices.sawVersion(it.release.tagName) }
    }

    /** When the viewer comes back, and when the device is `online` again. The first check belongs to the start. */
    fun look(online: Boolean = false) {
        val now = System.currentTimeMillis()
        app.scope.launch {
            loading.join()
            if (online && state.value.check == Check.FAILED || now - lastCheck > OFTEN && now - triedAt > RETRY_GAP) check(silent = true)
        }
    }

    /** While the app is closed: a notification instead of the sheet. */
    suspend fun announce() {
        loading.join()
        if (System.currentTimeMillis() - lastCheck > OFTEN) {
            check(silent = true)
            running?.join()
        }
        val version = state.value.offer?.release?.tagName ?: return
        if (version != skipped) app.notices.announceVersion(version)
    }

    fun check(silent: Boolean = false) {
        if (!silent) wanted = true
        if (running?.isActive == true) return
        triedAt = System.currentTimeMillis()
        state.update { it.copy(check = Check.RUNNING) }
        running = app.scope.launch {
            loading.join()
            val answered = ask(if (silent) 10_000 else 30_000)
            state.update { it.copy(check = if (answered) Check.DONE else Check.FAILED) }
            if (wanted && state.value.offer != null) state.update { it.copy(open = true) }
            wanted = false
            show()
        }
    }

    /** Whether GitHub answered: only it lists every release, so without it "up to date" is not proven. */
    private suspend fun ask(timeoutMs: Long): Boolean {
        val feed = app.scope.async { attempt { app.notices.read(force = true) } != null }
        // Kept whenever it comes, also when this check no longer waits for it.
        val releases = app.scope.async {
            val list = attempt { parseReleases(app.http.json(RELEASES, timeoutMs, "vispar-App")) } ?: return@async false
            github = list
            lastCheck = System.currentTimeMillis()
            renew()
            attempt { storage.set(LAST_CHECK, "$lastCheck") }
            true
        }
        val enough = app.scope.async {
            val sent = feed.await() && offerUpdate(emptyList(), app.notices.feed.value.releases, BuildConfig.VERSION_NAME, app.isTv) != null
            if (!sent) awaitCancellation()
            delay(GITHUB_GRACE_MS)
        }
        val answered = select {
            releases.onAwait { it }
            enough.onAwait { false }
        }
        enough.cancel()
        if (answered) withTimeoutOrNull(FEED_GRACE_MS) { feed.await() } else feed.await()
        return answered
    }

    private suspend fun <T : Any> attempt(run: suspend () -> T): T? = try {
        run()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /** The file for this device. */
    fun file(release: Release): ReleaseAsset? = pickAsset(release.assets, app.isTv)

    /** Opens the download in the browser. Without one the address is shown, and the sheet would hide it. */
    fun install(outside: Outside) {
        val release = state.value.offer?.release
        val url = release?.let { file(it)?.url ?: it.htmlUrl.ifEmpty { null } } ?: "$REPOSITORY/releases/latest"
        val opened = outside.browse(url)
        state.update { if (opened) it.copy(tried = true) else it.copy(open = false) }
    }

    fun dismiss() {
        val now = state.value
        if (now.offer?.required == true && !now.tried) return
        dismissed = now.offer?.release?.tagName
        state.update { it.copy(open = false) }
    }

    fun skip() {
        val offer = state.value.offer
        if (offer?.required == true) return
        val tag = offer?.release?.tagName
        if (tag != null) {
            skipped = tag
            app.scope.launch { attempt { storage.set(SKIPPED, tag) } }
        }
        dismiss()
    }
}
