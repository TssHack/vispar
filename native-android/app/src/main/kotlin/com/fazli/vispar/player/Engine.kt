package com.fazli.vispar.player

import android.content.Context
import android.view.SurfaceHolder
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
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

/** The servers of the films are often slow. */
private const val CONNECT_MS = 15_000
private const val READ_MS = 20_000

/** So much longer than its file says a film may be. */
private const val LONGER_MS = 4 * 3_600_000

/** How often the page hears of the time. */
private const val TICK_MS = 200L

/** Before asking again for a decoder that somebody else still holds. */
private const val RETRY_MS = 500L

/** Captions that a stream may hold. */
private val CAPTIONS = setOf(MimeTypes.APPLICATION_CEA608, MimeTypes.APPLICATION_CEA708)

private const val MAX_BUFFER = 96L * 1024 * 1024

/** Plays one file on one view, until [release]. Everything is called on the main thread. */
@OptIn(UnstableApi::class)
class Engine(context: Context, private val start: Double, paused: Boolean, private val stream: Boolean) : Playback, Player.Listener, SurfaceHolder.Callback {
    val decoder = Decoder(this, start)
    val view = Screen(context)

    private val renderers = Renderers(context)
    private val player = ExoPlayer.Builder(context, renderers)
        .setMediaSourceFactory(
            DefaultMediaSourceFactory(
                DefaultDataSource.Factory(
                    context,
                    DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true).setConnectTimeoutMs(CONNECT_MS).setReadTimeoutMs(READ_MS),
                ),
            ),
        )
        // What is read ahead lies in the memory of the app, and small TV boxes have little of it.
        .setLoadControl(DefaultLoadControl.Builder().setTargetBufferBytes(minOf(Runtime.getRuntime().maxMemory() / 4, MAX_BUFFER).toInt()).build())
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), false)
        // The headphones were pulled out.
        .setHandleAudioBecomingNoisy(true)
        // Some films are longer than their file says. The page itself notices one that stands still.
        .setStuckPlayingNotEndingTimeoutMs(LONGER_MS)
        .build()
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val sound = Sound(context, onPause = { if (loud > 0) pause() }, onQuiet = { quiet = it; applyVolume() })

    /** From 0 to 100. */
    private var loud = 100
    private var quiet = false

    /** A film with several sounds begins with the one it names itself. */
    private var heard = false

    /** The file has been ready once. */
    private var begun = false
    private var ended = false
    private var released = false

    /** Tries left for a decoder that is taken. A device has few, and another app may have been given ours. */
    private var tries = 1
    private var onScreen = false

    /** Its decoder was taken while it was not on the screen. */
    private var lost = false

    init {
        player.addListener(this)
        player.setVideoSurfaceView(view.picture)
        view.picture.holder.addCallback(this)
        player.playWhenReady = !paused
        main.launch { decoder.playing.collect { holdSound() } }
        main.launch {
            while (true) {
                delay(TICK_MS)
                if (player.isPlaying) tick()
            }
        }
    }

    /** Once the page has given its first commands. */
    fun open(url: String) {
        try {
            URI(url)
        } catch (_: URISyntaxException) {
            return decoder.fail("Invalid address")
        }
        // Always with a type: by the address alone it could ask for a kind of stream that is not in the app, and crash.
        val item = MediaItem.Builder().setUri(url.toUri()).setMimeType(if (stream) MimeTypes.APPLICATION_M3U8 else MimeTypes.VIDEO_UNKNOWN).build()
        // A live stream starts at its newest part.
        player.setMediaItem(item, if (start > 0) (start * 1000).roundToLong() else C.TIME_UNSET)
        player.prepare()
    }

    // What the player reports.

    override fun onPlaybackStateChanged(playbackState: Int) = report()
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = report()

    /** Of some files it is known only once they have been read to the end. */
    override fun onTimelineChanged(timeline: Timeline, reason: Int) = length()

    private fun length() {
        if (released || !begun) return
        decoder.onMovable(player.isCurrentMediaItemSeekable)
        if (player.duration != C.TIME_UNSET) decoder.onDuration(player.duration)
    }

    private fun report() {
        if (released) return
        val plays = player.playWhenReady
        when (player.playbackState) {
            Player.STATE_READY -> {
                ended = false
                begun = true
                length()
                tick()
                if (plays) decoder.onPlaying() else decoder.onPaused()
            }
            Player.STATE_BUFFERING -> {
                ended = false
                if (!begun) return
                if (!plays) return decoder.onPaused()
                if (!decoder.playing.value) decoder.onPlaying()
                decoder.onBuffering()
            }
            Player.STATE_ENDED -> {
                if (ended) return
                ended = true
                length()
                tick()
                decoder.onStopped()
            }
        }
    }

    private fun tick() = decoder.onTime(player.currentPosition)

    override fun onTracksChanged(tracks: Tracks) {
        if (released || tracks.isEmpty) return
        // It would go on without the sound, or without the picture, and say nothing.
        if (listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).any { tracks.containsType(it) && !tracks.isTypeSupported(it, true) }) {
            decoder.fail("Unsupported codec")
            return player.stop()
        }
        decoder.onTracks(list(tracks, C.TRACK_TYPE_AUDIO), list(tracks, C.TRACK_TYPE_TEXT))
        if (!heard && tracks.containsType(C.TRACK_TYPE_AUDIO)) {
            heard = true
            // Left alone, the player would take the language of the device. The page may have asked for another one just now.
            if (player.trackSelectionParameters.overrides.keys.none { it.type == C.TRACK_TYPE_AUDIO }) firstSound(tracks)?.let(::audio)
        }
    }

    /** Not in a stream: there the tracks are also the qualities of one sound. */
    private fun firstSound(tracks: Tracks): String? {
        val sounds = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO && it.isTrackSupported(0, true) }
        if (stream || sounds.size < 2) return null
        val own = sounds.find { it.getTrackFormat(0).selectionFlags and C.SELECTION_FLAG_DEFAULT != 0 } ?: sounds.first()
        return if (own.isSelected) null else "${own.mediaTrackGroup.id}/0"
    }

    private fun list(tracks: Tracks, type: Int) = tracks.groups.filter { it.type == type }.flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it, true) }.mapNotNull {
            val format = group.getTrackFormat(it)
            // Streams that do not say whether they have captions get such a track in any case.
            if (format.sampleMimeType in CAPTIONS && format.language == null && format.label == null) return@mapNotNull null
            EngineTrack("${group.mediaTrackGroup.id}/$it", format.label.orEmpty(), format.language ?: "und", group.isTrackSelected(it))
        }
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) = view.shape(videoSize)
    override fun onRenderedFirstFrame() = view.uncover()
    override fun onCues(cueGroup: CueGroup) = view.subtitles.setCues(cueGroup.cues)

    override fun onPlayerError(error: PlaybackException) {
        if (released) return
        if (error.errorCode !in TAKEN || tries == 0) return decoder.fail(reason(error))
        tries--
        if (!onScreen) {
            lost = true
            return
        }
        decoder.onBuffering()
        main.launch {
            delay(RETRY_MS)
            player.prepare()
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        onScreen = true
        tries = 1
        if (lost && !released) player.prepare()
        lost = false
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        onScreen = false
    }

    // What the page says.

    override fun play() {
        if (released) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        player.play()
    }

    override fun pause() {
        if (!released) player.pause()
    }

    override fun seek(seconds: Double) {
        if (released) return
        // A live stream may not be able to. Before the file is open nobody knows.
        if (begun && !player.isCurrentMediaItemSeekable) tick() else player.seekTo((seconds * 1000).roundToLong())
    }

    override fun rate(rate: Double) {
        if (!released) player.setPlaybackSpeed(rate.toFloat())
    }

    override fun volume(volume: Double, muted: Boolean) {
        loud = if (muted) 0 else (volume * 100).roundToInt()
        applyVolume()
        holdSound()
    }

    private fun applyVolume() {
        if (!released) player.volume = loud / 100f * if (quiet) 0.5f else 1f
    }

    private fun holdSound() {
        if (!released) sound.want(decoder.playing.value && loud > 0)
    }

    override fun audio(id: String) = select(C.TRACK_TYPE_AUDIO, id)
    override fun subtitle(id: String?) = select(C.TRACK_TYPE_TEXT, id)

    private fun select(type: Int, id: String?) {
        if (released) return
        val choice = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, id == null)
        if (id != null) {
            val group = player.currentTracks.groups.find { it.type == type && it.mediaTrackGroup.id == id.substringBeforeLast('/') } ?: return
            choice.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, id.substringAfterLast('/').toInt()))
        }
        player.trackSelectionParameters = choice.build()
    }

    /** For the subtitles that the engine draws itself. */
    fun subtitleDelay(ms: Int) {
        renderers.subtitleDelayUs = ms * 1000L
    }

    /** contain, cover or fill */
    fun fit(fit: String) = view.fit(fit)

    fun release() {
        if (released) return
        released = true
        main.cancel()
        sound.release()
        player.removeListener(this)
        view.picture.holder.removeCallback(this)
        player.release()
    }
}

private val TAKEN = setOf(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED)

/** In the words that the rules of the player know, and never with the address: it can be a signed one. */
@OptIn(UnstableApi::class)
private fun reason(error: PlaybackException): String = when (error.errorCode) {
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "Network failed"
    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, PlaybackException.ERROR_CODE_TIMEOUT -> "Network timeout"
    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Response code: ${(error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode}"
    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED -> "Cleartext not permitted"
    in PlaybackException.ERROR_CODE_DECODER_INIT_FAILED..<PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED -> "Unsupported format"
    // Also a page that a filter sent in place of the film.
    else -> "Playback could not open the file"
}
