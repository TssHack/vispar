package com.fazli.vispar.player

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock
import kotlin.math.abs
import kotlin.math.roundToLong

/** The system counts on by itself. It hears of the time again only when the film is elsewhere. */
private const val DRIFT_MS = 1500

/** What can be done to the film from outside the page. */
interface Remote {
    fun play()
    fun pause()
    fun seekTo(seconds: Double)

    /** -1 or 1 */
    fun skip(side: Int)
    fun next()
}

/** What the film does now. Times in seconds. */
data class Told(
    val title: String,
    val subtitle: String,
    /** Or it will, once enough of it is there: a button then means "pause". */
    val playing: Boolean,
    val waiting: Boolean,
    val time: Double,
    val duration: Double,
    val rate: Double,
    val movable: Boolean,
    val next: Boolean,
)

/** Takes the buttons of headphones, watches and cars and of the small window, and tells them what plays. On the main thread. */
class MediaButtons(context: Context) {
    private val session = MediaSession(context, "Vispar")
    private var remote: Remote? = null

    private var told: Told? = null
    private var toldAt = 0L

    init {
        // Newer versions always send both.
        @Suppress("DEPRECATION")
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                remote?.play()
            }

            override fun onPause() {
                remote?.pause()
            }

            override fun onStop() {
                remote?.pause()
            }

            override fun onSeekTo(pos: Long) {
                remote?.seekTo(pos / 1000.0)
            }

            override fun onRewind() {
                remote?.skip(-1)
            }

            override fun onFastForward() {
                remote?.skip(1)
            }

            override fun onSkipToNext() {
                if (told?.next == true) remote?.next()
            }
        })
    }

    /** Null while nobody sees the film: then no button may start it. */
    fun give(remote: Remote?) {
        this.remote = remote
        // Or the system would take it for one that still plays.
        if (remote == null) told?.let { tell(it.copy(playing = false, waiting = false)) }
        session.isActive = remote != null
    }

    fun tell(now: Told) {
        val before = told
        val at = SystemClock.elapsedRealtime()
        if (before == null || before.title != now.title || before.subtitle != now.subtitle || before.duration != now.duration) {
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, now.subtitle)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, if (now.duration > 0) (now.duration * 1000).roundToLong() else -1)
                    .build(),
            )
        } else {
            val runs = before.playing && !before.waiting
            val expected = before.time + if (runs) (at - toldAt) / 1000.0 * before.rate else 0.0
            if (before.copy(time = now.time) == now && abs(now.time - expected) * 1000 < DRIFT_MS) return
        }
        told = now
        toldAt = at
        var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
        if (now.movable) actions = actions or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_REWIND or PlaybackState.ACTION_FAST_FORWARD
        if (now.next) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
        val state = if (now.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(state, (now.time * 1000).roundToLong(), if (now.playing && !now.waiting) now.rate.toFloat() else 0f, at)
                .build(),
        )
    }

    fun release() {
        give(null)
        session.release()
    }
}
