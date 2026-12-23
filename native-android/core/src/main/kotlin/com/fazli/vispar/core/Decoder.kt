package com.fazli.vispar.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class PlayStatus { LOADING, READY, ERROR }

/** What a decoder can be told. Times in seconds, volume from 0 to 1. */
interface Playback {
    fun play()
    fun pause()
    fun seek(seconds: Double)
    fun rate(rate: Double)
    fun volume(volume: Double, muted: Boolean)
    fun audio(id: String)

    /** Null for none. */
    fun subtitle(id: String?)
}

/** A sound or subtitle track inside the file. */
data class EngineTrack(val id: String, val name: String, val language: String, val selected: Boolean)

private const val NOT_SEEKABLE = "Media not seekable"

/** Before this the clock may not move: a jump could cut off the part that starts the picture. */
private const val SETTLED_MS = 500L

/**
 * One file being played, from its first byte to its end or failure. The page reads the state here and
 * gives its commands here. The decoder reports to it, from the same thread.
 *
 * A decoder tells of changes only: it is silent when told to play while playing, and refuses to jump
 * before the file is open and after it has ended. Both are kept in mind here.
 *
 * `paused`: starts without playing. It then runs without sound until the first picture and stops on it.
 * `holdSeeks`: every jump waits until the clock has moved a little, the start position too.
 */
class Decoder(private val native: Playback, paused: Boolean = false, start: Double = 0.0, private val holdSeeks: Boolean = false) {
    private val mutableStatus = MutableStateFlow(PlayStatus.LOADING)
    val status: StateFlow<PlayStatus> = mutableStatus.asStateFlow()

    /** Why it failed. */
    var error: String? = null
        private set

    private val mutablePlaying = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = mutablePlaying.asStateFlow()

    private val mutableTime = MutableStateFlow(0.0)
    val time: StateFlow<Double> = mutableTime.asStateFlow()

    private val mutableDuration = MutableStateFlow(0.0)
    val duration: StateFlow<Double> = mutableDuration.asStateFlow()

    private val mutableAudio = MutableStateFlow<List<EngineTrack>>(emptyList())
    val audio: StateFlow<List<EngineTrack>> = mutableAudio.asStateFlow()

    private val mutableSubtitles = MutableStateFlow<List<EngineTrack>>(emptyList())
    val subtitles: StateFlow<List<EngineTrack>> = mutableSubtitles.asStateFlow()

    /** How many times the film has reached its end. */
    private val mutableEndings = MutableStateFlow(0)
    val endings: StateFlow<Int> = mutableEndings.asStateFlow()

    private val mutableRate = MutableStateFlow(1.0)
    val rate: StateFlow<Double> = mutableRate.asStateFlow()

    private val mutableMuted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = mutableMuted.asStateFlow()

    var volume = 1.0
        private set

    /** Running without sound until the first picture. */
    private var preview = paused
    private var waiting = if (holdSeeks) start else 0.0
    private var target = 0.0
    private var running = false
    private var refused = false
    private var clock = 0L

    // What the page says.

    fun play() {
        val runs = preview && running
        preview = false
        sound()
        native.play()
        // It runs already, so nothing will report this.
        if (runs) onPlaying()
    }

    fun pause() {
        preview = false
        native.pause()
    }

    fun seek(seconds: Double) {
        if (!seconds.isFinite()) return
        val length = duration.value
        target = seconds.coerceIn(0.0, if (length > 0) length else Double.MAX_VALUE)
        mutableTime.value = target
        val now = running && !(holdSeeks && clock < SETTLED_MS)
        waiting = if (now) 0.0 else target
        if (now) native.seek(target)
    }

    fun seekBy(seconds: Double) = seek(time.value + seconds)

    fun rate(rate: Double) {
        mutableRate.value = rate
        native.rate(rate)
    }

    fun volume(volume: Double) {
        this.volume = volume.coerceIn(0.0, 1.0)
        sound()
    }

    fun mute(muted: Boolean) {
        mutableMuted.value = muted
        sound()
    }

    private fun sound() = native.volume(volume, preview || muted.value)

    fun audio(id: String) {
        if (audio.value.any { it.id == id }) native.audio(id)
    }

    fun subtitle(id: String?) {
        if (id == null || subtitles.value.any { it.id == id }) native.subtitle(id)
    }

    // What the decoder reports.

    private fun status(status: PlayStatus, message: String? = null) {
        // A failure is final: the next try gets a decoder of its own.
        if (this.status.value == PlayStatus.ERROR) return
        if (message != null) error = message
        mutableStatus.value = status
        if (status == PlayStatus.ERROR) mutablePlaying.value = false
    }

    fun fail(message: String) = status(PlayStatus.ERROR, message)

    fun onDuration(ms: Long) {
        if (ms > 0) mutableDuration.value = ms / 1000.0
    }

    fun onPlaying() {
        running = true
        if (preview || status.value == PlayStatus.ERROR) return
        status(PlayStatus.READY)
        mutablePlaying.value = true
    }

    fun onPaused() {
        status(PlayStatus.READY)
        mutablePlaying.value = false
    }

    /** From 0 to 1. */
    fun onBuffering(part: Float) {
        if (playing.value) status(if (part >= 1) PlayStatus.READY else PlayStatus.LOADING)
    }

    fun onTime(ms: Long) {
        clock = ms
        if (waiting > 0) {
            if (ms < SETTLED_MS) return
            running = true
            seek(waiting)
            return
        }
        if (ms < 0) return
        mutableTime.value = ms / 1000.0
        if (preview && ms > 0) pause()
    }

    /** It does not say why: a missing server, a refusal and an unknown codec all look the same. */
    fun onError(message: String) {
        if (message != NOT_SEEKABLE) return fail("Playback could not open the file")
        // A live stream, or a file that is still being opened. Ask once more, then go on without.
        if (!refused) waiting = target
        refused = true
    }

    fun onNotSeekable() = onError(NOT_SEEKABLE)

    fun onStopped() {
        running = false
        refused = false
        // Playing again opens the file from the start.
        clock = 0
        if (status.value == PlayStatus.ERROR) return
        when {
            duration.value > 0 && time.value >= duration.value - 2 -> {
                mutablePlaying.value = false
                mutableEndings.value++
            }
            playing.value -> fail("Playback stopped early")
        }
    }

    /** A language that is "und" is not one. */
    fun onTracks(audio: List<EngineTrack>, subtitles: List<EngineTrack>) {
        fun named(list: List<EngineTrack>) = list.mapIndexed { i, t ->
            val language = if (t.language.equals("und", ignoreCase = true)) "" else t.language
            t.copy(language = language, name = t.name.ifEmpty { language }.ifEmpty { "${i + 1}" })
        }
        mutableAudio.value = named(audio)
        mutableSubtitles.value = named(subtitles)
    }
}
