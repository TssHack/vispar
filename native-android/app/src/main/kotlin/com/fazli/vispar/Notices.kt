package com.fazli.vispar

import com.fazli.vispar.core.Feed
import com.fazli.vispar.core.Format
import com.fazli.vispar.core.KeyValueStore
import com.fazli.vispar.core.Notice
import com.fazli.vispar.core.SeenNotices
import com.fazli.vispar.core.StoreJson
import com.fazli.vispar.core.Stored
import com.fazli.vispar.core.noticesFor
import com.fazli.vispar.core.parseFeed
import com.fazli.vispar.core.readSeenNotices
import com.fazli.vispar.core.remember
import com.fazli.vispar.data.json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Coming back to the app does not ask again within this time. */
private const val MIN_GAP = 5 * 60_000L
private const val TIMEOUT_MS = 10_000L

/** Far more than are ever live at once. */
private const val KEEP = 100

/** What the owner sends from the server: messages, and updates. An extra, so it never shows an error. */
class Notices(private val app: VisparApp, storage: KeyValueStore) {
    val seen = Stored("vispar.notices", SeenNotices(), storage, app.scope, ::readSeenNotices) { it, _ -> StoreJson.encodeToJsonElement(SeenNotices.serializer(), it) }

    private val state = MutableStateFlow(Feed())
    val feed = state.asStateFlow()

    /** A build for another server without a key asks that one for everything. */
    private val server = BuildConfig.API_BASE.takeIf { it.isNotEmpty() && BuildConfig.API_KEY.isEmpty() }?.trimEnd('/') ?: PUBLIC_API

    private var askedAt = 0L
    private var asking: Deferred<Feed>? = null

    /** Calls at the same time share one request. A failure keeps what is known. */
    suspend fun read(force: Boolean = false, timeoutMs: Long = TIMEOUT_MS): Feed {
        asking?.let { return it.await() }
        if (!force && askedAt != 0L && System.currentTimeMillis() - askedAt < MIN_GAP) return state.value
        // Not started before it is known here: it could end at once.
        val request = app.scope.async(start = CoroutineStart.LAZY) {
            try {
                parseFeed(app.http.json("$server/notices", timeoutMs)).also {
                    // Known first, or a message that was closed long ago would show for a moment.
                    seen.load()
                    state.value = it
                    askedAt = System.currentTimeMillis()
                }
            } finally {
                asking = null
            }
        }
        asking = request
        return request.await()
    }

    fun live(feed: Feed): List<Notice> = noticesFor(feed.notices, app.isTv, BuildConfig.VERSION_NAME, System.currentTimeMillis())

    /**
     * A notification of the newest new message. The others are only marked, so that they never come as a flood.
     * One that opens over the page needs none while the viewer is there.
     */
    private suspend fun announce() {
        app.settings.load()
        // Unknown, it could be one that was closed long ago.
        if (!seen.load() || !app.settings.value.value.notifyNotices || !app.notifier.allowed) return
        val (closed, notified) = seen.value.value
        val fresh = live(state.value).filter { it.notify && it.id !in closed && it.id !in notified && !(it.popup && app.inFront) }
        val newest = fresh.firstOrNull() ?: return
        if (app.notifier.show(Kind.MESSAGES, newest.title, newest.body, newest.url ?: "/")) seen.update { s -> s.copy(notified = remember(s.notified, fresh.map { it.id }, KEEP)) }
    }

    /** The viewer has seen the sheet of this version: no notification of it any more. */
    fun sawVersion(version: String) {
        val id = "update-$version"
        if (id !in seen.value.value.notified) seen.update { it.copy(notified = remember(it.notified, listOf(id), KEEP)) }
    }

    /** Tells about a new version once, for when nobody sees its sheet. */
    suspend fun announceVersion(version: String) {
        app.settings.load()
        val id = "update-$version"
        if (!seen.load() || !app.settings.value.value.notifyNotices || id in seen.value.value.notified) return
        // Opened meanwhile, the app shows the sheet.
        if (app.inFront) return
        val name = Format(latin = app.settings.value.value.digits == "en").version(version)
        if (app.notifier.show(Kind.MESSAGES, "نسخه‌ی جدید ویسپار آماده است", "نسخه‌ی $name را از داخل برنامه دانلود کنید.")) seen.update { it.copy(notified = remember(it.notified, listOf(id), KEEP)) }
    }

    suspend fun look() {
        try {
            read()
            announce()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The next look tries again.
        }
    }

    fun close(id: String) = seen.update { it.copy(closed = remember(it.closed, listOf(id), KEEP)) }
}
