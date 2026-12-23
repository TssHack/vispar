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

/**
 * One file being played, from its first byte to its end or failure. The page reads the state here and
 * gives its commands here. The decoder reports to it, from the same thread.
 * It takes commands at any time, also before the file is open.
 */
class Decoder(private val native: Playback, start: Double = 0.0) {
    private val mutableStatus = MutableStateFlow(PlayStatus.LOADING)
    val status: StateFlow<PlayStatus> = mutableStatus.asStateFlow()

    /** Why it failed. */
    var error: String? = null
        private set

    private val mutablePlaying = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = mutablePlaying.asStateFlow()

    private val mutableTime = MutableStateFlow(start)
    val time: StateFlow<Double> = mutableTime.asStateFlow()

    private val mutableDuration = MutableStateFlow(0.0)
    val duration: StateFlow<Double> = mutableDuration.asStateFlow()

    private val mutableAudio = MutableStateFlow<List<EngineTrack>>(emptyList())
    val audio: StateFlow<List<EngineTrack>> = mutableAudio.asStateFlow()

    private val mutableSubtitles = MutableStateFlow<List<EngineTrack>>(emptyList())
    val subtitles: StateFlow<List<EngineTrack>> = mutableSubtitles.asStateFlow()

    /** Whether it can go to another place. A file without a table of its places plays only from its start on. */
    var movable = true
        private set

    /** How many times the film has reached its end. */
    private val mutableEndings = MutableStateFlow(0)
    val endings: StateFlow<Int> = mutableEndings.asStateFlow()

    private val mutableRate = MutableStateFlow(1.0)
    val rate: StateFlow<Double> = mutableRate.asStateFlow()

    private val mutableMuted = MutableStateFlow(false)
    val muted: StateFlow<Boolean> = mutableMuted.asStateFlow()

    var volume = 1.0
        private set

    // What the page says.

    fun play() = native.play()

    fun pause() = native.pause()

    fun seek(seconds: Double) {
        if (!seconds.isFinite() || !movable) return
        val length = duration.value
        val target = seconds.coerceIn(0.0, if (length > 0) length else Double.MAX_VALUE)
        mutableTime.value = target
        native.seek(target)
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

    private fun sound() = native.volume(volume, muted.value)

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

    fun onMovable(movable: Boolean) {
        this.movable = movable
    }

    fun onPlaying() {
        if (status.value == PlayStatus.ERROR) return
        status(PlayStatus.READY)
        mutablePlaying.value = true
    }

    fun onPaused() {
        status(PlayStatus.READY)
        mutablePlaying.value = false
    }

    /** Until it reports playing or paused again. */
    fun onBuffering() {
        if (playing.value) status(PlayStatus.LOADING)
    }

    fun onTime(ms: Long) {
        if (ms >= 0) mutableTime.value = ms / 1000.0
    }

    fun onStopped() {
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
