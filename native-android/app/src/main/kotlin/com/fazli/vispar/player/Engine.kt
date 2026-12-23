package com.fazli.vispar.player

import android.content.Context
import android.graphics.Matrix
import android.net.Uri
import android.view.TextureView
import com.fazli.vispar.core.Decoder
import com.fazli.vispar.core.EngineTrack
import com.fazli.vispar.core.Playback
import java.net.URI
import java.net.URISyntaxException
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout

/** With the accelerated decoder the picture of a stream can stop while its sound goes on, after its quality has changed. */
private val STREAM_OPTIONS = listOf("--codec=avcodec,all", "--avcodec-hw=none")

/** This version of the library sends one event under a number that it does not know itself, and stops the app over it. */
private const val RECORD_CHANGED = 293

private class Player(vlc: LibVLC) : MediaPlayer(vlc) {
    override fun onEventNative(eventType: Int, arg1: Long, arg2: Long, argf1: Float, args1: String?): Event? =
        super.onEventNative(if (eventType == RECORD_CHANGED) Event.RecordChanged else eventType, arg1, arg2, argf1, args1)
}

/**
 * Plays one file on one view, until [release]. Everything is called on the main thread; what can take long
 * goes to a thread of its own, one thing after the other.
 */
class Engine(context: Context, private val start: Double, paused: Boolean, private val stream: Boolean) : Playback {
    val decoder = Decoder(this, paused, start, holdSeeks = stream)
    val view = VLCVideoLayout(context)

    private val vlc = LibVLC(context, if (stream) STREAM_OPTIONS else emptyList())
    private val player: MediaPlayer = Player(vlc)
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** It outlives the page: closing a connection can take a while. */
    private val work = CoroutineScope(Dispatchers.IO.limitedParallelism(1))
    private val sound = Sound(context, onPause = { if (loud > 0) pause() }, onQuiet = { quiet = it; applyVolume() })

    /** From 0 to 100. */
    private var loud = 100
    private var quiet = false
    private var rate = 1f
    private var subtitleDelayMs = 0L
    private var fit = "contain"
    private var opened = false
    private var first = true
    private var released = false

    init {
        player.setEventListener { onEvent(it) }
        // Not with the events: after a silent start the page is told that it plays without one.
        main.launch { decoder.playing.collect { holdSound() } }
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> applyFit() }
    }

    /** Once the page has given its first commands. */
    fun open(url: String) {
        try {
            URI(url)
        } catch (_: URISyntaxException) {
            return decoder.fail("Invalid address")
        }
        val media = Media(vlc, Uri.parse(url))
        player.setMedia(media)
        media.release()
        attach()
        opened = true
        player.play()
    }

    private fun attach() = player.attachViews(view, null, true, true)

    private fun onEvent(event: MediaPlayer.Event) {
        if (released) return
        when (event.type) {
            MediaPlayer.Event.Buffering -> decoder.onBuffering(event.buffering / 100)
            MediaPlayer.Event.Playing -> {
                decoder.onPlaying()
                if (first) setUp()
                first = false
            }
            MediaPlayer.Event.Paused -> {
                decoder.onPaused()
            }
            MediaPlayer.Event.Stopped -> {
                decoder.onStopped()
                // The next start needs a fresh surface.
                player.detachViews()
                attach()
                first = true
            }
            MediaPlayer.Event.EncounteredError -> {
                decoder.onError("Player encountered an error")
                later { stop() }
            }
            MediaPlayer.Event.TimeChanged -> decoder.onTime(player.getTime())
            MediaPlayer.Event.LengthChanged -> decoder.onDuration(event.lengthChanged)
            MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted -> tellTracks()
            MediaPlayer.Event.ESSelected -> {
                tellTracks()
                if (event.esChangedType == IMedia.Track.Type.Video) applyFit()
            }
        }
    }

    /** What it forgets, or does not take, before a file runs. */
    private fun setUp() {
        // A stream is moved by the decoder itself, once it runs.
        val from = if (opened && !stream) start else 0.0
        opened = false
        main.launch {
            player.setScale(0f)
            player.setRate(rate)
            if (from > 0) player.setTime((from * 1000).roundToLong())
            player.setSpuDelay(subtitleDelayMs * 1000)
            applyVolume()
            // It takes no volume until its sound runs, and does not say when that is.
            repeat(3) {
                delay(500)
                applyVolume()
            }
        }
    }

    private fun tellTracks() {
        fun tracks(type: Int) = player.getTracks(type).orEmpty().map { EngineTrack(it.id, it.name.orEmpty(), it.language ?: "und", it.selected) }
        decoder.onTracks(tracks(IMedia.Track.Type.Audio), tracks(IMedia.Track.Type.Text))
    }

    private fun later(run: MediaPlayer.() -> Unit) {
        work.launch { if (!player.isReleased) player.run() }
    }

    override fun play() = later { play() }
    override fun pause() = later { pause() }

    override fun seek(seconds: Double) {
        if (released) return
        if (player.isSeekable) player.setTime((seconds * 1000).roundToLong()) else decoder.onNotSeekable()
    }

    override fun rate(rate: Double) {
        this.rate = rate.toFloat()
        if (!released) player.setRate(this.rate)
    }

    override fun volume(volume: Double, muted: Boolean) {
        loud = if (muted) 0 else (volume * 100).roundToInt()
        applyVolume()
        holdSound()
    }

    private fun applyVolume() {
        if (!released) player.setVolume(if (quiet) loud / 2 else loud)
    }

    private fun holdSound() {
        if (!released) sound.want(decoder.playing.value && loud > 0)
    }

    override fun audio(id: String) {
        if (!released) player.selectTrack(id)
    }

    override fun subtitle(id: String?) {
        if (released) return
        if (id == null) player.unselectTrackType(IMedia.Track.Type.Text) else player.selectTrack(id)
    }

    /** For the subtitles that the engine draws itself. */
    fun subtitleDelay(ms: Int) {
        subtitleDelayMs = ms.toLong()
        if (!released) player.setSpuDelay(subtitleDelayMs * 1000)
    }

    /** contain, cover or fill */
    fun fit(fit: String) {
        this.fit = fit
        applyFit()
    }

    private fun applyFit() {
        if (released) return
        val picture = view.findViewById<TextureView>(org.videolan.R.id.texture_video) ?: return
        val video = player.getSelectedTrack(IMedia.Track.Type.Video) as? IMedia.VideoTrack
        val matrix = Matrix()
        if (video != null && video.width > 0 && video.height > 0 && picture.width > 0 && picture.height > 0) {
            // The engine has fitted the picture into the view. How much larger the view is, in one of the two directions.
            val wider = (video.width.toFloat() / video.height) / (picture.width.toFloat() / picture.height)
            val x = if (wider > 1) 1f else 1 / wider
            val y = if (wider > 1) wider else 1f
            when (fit) {
                "cover" -> maxOf(x, y).let { matrix.setScale(it, it, picture.width / 2f, picture.height / 2f) }
                "fill" -> matrix.setScale(x, y, picture.width / 2f, picture.height / 2f)
            }
        }
        picture.setTransform(matrix)
    }

    fun release() {
        if (released) return
        released = true
        main.cancel()
        sound.release()
        player.setEventListener(null)
        if (player.getVLCVout().areViewsAttached()) player.detachViews()
        work.launch {
            player.release()
            vlc.release()
        }
    }
}
