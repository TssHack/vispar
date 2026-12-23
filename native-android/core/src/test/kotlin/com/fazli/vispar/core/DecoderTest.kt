package com.fazli.vispar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the decoder reports and what the page says, in the orders in which they really come. */
class DecoderTest {
    private class Native : Playback {
        val said = mutableListOf<String>()
        override fun play() { said += "play" }
        override fun pause() { said += "pause" }
        override fun seek(seconds: Double) { said += "seek $seconds" }
        override fun rate(rate: Double) { said += "rate $rate" }
        override fun volume(volume: Double, muted: Boolean) { said += if (muted) "silent" else "volume $volume" }
        override fun audio(id: String) { said += "audio $id" }
        override fun subtitle(id: String?) { said += "subtitle $id" }

        val seeks get() = said.filter { it.startsWith("seek") }
    }

    private val native = Native()
    private fun decoder(paused: Boolean = false, start: Double = 0.0, holdSeeks: Boolean = false) = Decoder(native, paused, start, holdSeeks)

    @Test fun `a paused start stops on its first picture`() {
        val d = decoder(paused = true)
        d.volume(1.0)
        assertEquals(listOf("silent"), native.said)
        d.onPlaying()
        assertFalse(d.playing.value)
        d.onTime(0)
        assertFalse("pause" in native.said)
        d.onTime(40)
        assertEquals("pause", native.said.last())
        d.onPaused()
        assertEquals(PlayStatus.READY, d.status.value)
    }

    @Test fun `play during the silent start is reported, and has sound`() {
        val d = decoder(paused = true)
        d.onPlaying()
        d.play()
        assertEquals(listOf("volume 1.0", "play"), native.said)
        assertTrue(d.playing.value)
        assertEquals(PlayStatus.READY, d.status.value)
        d.onTime(900)
        assertFalse("pause" in native.said)
        d.pause()
        assertEquals("pause", native.said.last())
    }

    @Test fun `play before the file is open waits for it`() {
        val d = decoder(paused = true)
        d.play()
        assertFalse(d.playing.value)
        d.onPlaying()
        assertTrue(d.playing.value)
    }

    @Test fun `a finished film plays again without a jump`() {
        val d = decoder()
        d.onDuration(10_000)
        d.onPlaying()
        d.onTime(9800)
        d.onStopped()
        assertFalse(d.playing.value)
        assertEquals(1, d.endings.value)
        assertEquals(PlayStatus.READY, d.status.value)
        d.seek(0.0)
        d.play()
        assertEquals(emptyList<String>(), native.seeks)
        d.onPlaying()
        d.onTime(300)
        assertTrue(d.playing.value)
        assertEquals(0.3, d.time.value, 0.0)
    }

    @Test fun `a jump before the file is open is made once, later`() {
        val d = decoder()
        d.seek(42.0)
        d.onPlaying()
        d.onTime(100)
        assertEquals(42.0, d.time.value, 0.0)
        assertEquals(emptyList<String>(), native.seeks)
        d.onTime(600)
        assertEquals(listOf("seek 42.0"), native.seeks)
        d.onTime(42_100)
        assertEquals(42.1, d.time.value, 0.0)
        assertEquals(1, native.seeks.size)
    }

    @Test fun `a stream that cannot jump keeps playing`() {
        val d = decoder()
        d.onPlaying()
        d.seek(30.0)
        d.onNotSeekable()
        d.onTime(5000)
        d.onNotSeekable()
        d.onTime(5200)
        assertEquals(2, native.seeks.size)
        assertEquals(PlayStatus.READY, d.status.value)
        assertEquals(5.2, d.time.value, 0.0)
    }

    @Test fun `the start of a stream waits for the clock, and failures still count`() {
        val d = decoder(start = 12.0, holdSeeks = true)
        d.onPlaying()
        d.onTime(499)
        assertEquals(emptyList<String>(), native.seeks)
        d.onTime(500)
        assertEquals(listOf("seek 12.0"), native.seeks)
        d.onError("Player encountered an error")
        assertEquals(PlayStatus.ERROR, d.status.value)
        // Nothing that comes later takes it back.
        d.onPlaying()
        assertEquals(PlayStatus.ERROR, d.status.value)
    }

    @Test fun `a jump right after the start of a stream waits too`() {
        val d = decoder(holdSeeks = true)
        d.onPlaying()
        d.onTime(100)
        d.seek(30.0)
        d.onTime(499)
        assertEquals(emptyList<String>(), native.seeks)
        d.onTime(500)
        d.seek(90.0)
        assertEquals(listOf("seek 30.0", "seek 90.0"), native.seeks)
    }

    @Test fun `other files jump at once`() {
        val d = decoder()
        d.onPlaying()
        d.onTime(100)
        d.seek(30.0)
        assertEquals(listOf("seek 30.0"), native.seeks)
    }

    @Test fun `a jump stays inside the film`() {
        val d = decoder()
        d.onPlaying()
        d.onDuration(100_000)
        d.seek(500.0)
        d.seekBy(-900.0)
        d.seek(Double.NaN)
        assertEquals(listOf("seek 100.0", "seek 0.0"), native.seeks)
    }

    @Test fun `stopping in the middle is a failure`() {
        val d = decoder()
        d.onDuration(100_000)
        d.onPlaying()
        d.onTime(50_000)
        d.onStopped()
        assertEquals("Playback stopped early", d.error)
        assertEquals(0, d.endings.value)
    }

    @Test fun `after a failure nothing plays, whatever is still reported`() {
        val d = decoder()
        d.onDuration(100_000)
        d.onPlaying()
        d.onTime(99_000)
        d.onError("x")
        assertFalse(d.playing.value)
        d.onPlaying()
        d.onStopped()
        assertFalse(d.playing.value)
        assertEquals(PlayStatus.ERROR, d.status.value)
        assertEquals(0, d.endings.value)
    }

    @Test fun `loading shows only while playing`() {
        val d = decoder()
        d.onPlaying()
        d.onBuffering(0.4f)
        assertEquals(PlayStatus.LOADING, d.status.value)
        d.onBuffering(1f)
        assertEquals(PlayStatus.READY, d.status.value)
        d.onPaused()
        d.onBuffering(0.4f)
        assertEquals(PlayStatus.READY, d.status.value)
    }

    @Test fun `tracks have a name, and only those of the file can be chosen`() {
        val d = decoder()
        d.onTracks(listOf(EngineTrack("a1", "", "UND", true), EngineTrack("a2", "", "fa", false)), listOf(EngineTrack("s1", "Farsi", "per", false)))
        assertEquals(listOf("1" to "", "fa" to "fa"), d.audio.value.map { it.name to it.language })
        d.audio("a2")
        d.audio("gone")
        d.subtitle("s1")
        d.subtitle("gone")
        d.subtitle(null)
        assertEquals(listOf("audio a2", "subtitle s1", "subtitle null"), native.said)
    }
}
