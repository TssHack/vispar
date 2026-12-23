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
    private fun decoder(start: Double = 0.0) = Decoder(native, start)

    @Test fun `a paused start is ready without having played`() {
        val d = decoder(start = 12.0)
        assertEquals(12.0, d.time.value, 0.0)
        d.onTime(12_000)
        d.onPaused()
        assertEquals(PlayStatus.READY, d.status.value)
        assertFalse(d.playing.value)
        assertEquals(emptyList<String>(), native.said)
    }

    @Test fun `play before the file is open waits for it`() {
        val d = decoder()
        d.play()
        assertEquals(listOf("play"), native.said)
        assertFalse(d.playing.value)
        d.onPlaying()
        assertTrue(d.playing.value)
    }

    @Test fun `a jump before the file is open starts from where it will start`() {
        val d = decoder(start = 3000.0)
        d.seekBy(10.0)
        assertEquals(listOf("seek 3010.0"), native.seeks)
        assertEquals(3010.0, d.time.value, 0.0)
    }

    @Test fun `a file that only plays from its start stays where it is`() {
        val d = decoder()
        d.onPlaying()
        d.onTime(5000)
        d.onMovable(false)
        d.seek(60.0)
        d.seekBy(10.0)
        assertEquals(emptyList<String>(), native.seeks)
        assertEquals(5.0, d.time.value, 0.0)
        d.onMovable(true)
        d.seekBy(10.0)
        assertEquals(listOf("seek 15.0"), native.seeks)
    }

    @Test fun `a finished film plays again, from any place`() {
        val d = decoder()
        d.onDuration(10_000)
        d.onPlaying()
        d.onTime(9800)
        d.onStopped()
        assertFalse(d.playing.value)
        assertEquals(1, d.endings.value)
        assertEquals(PlayStatus.READY, d.status.value)
        d.seekBy(-5.0)
        assertEquals(1, native.seeks.size)
        d.onPlaying()
        d.onTime(5000)
        assertTrue(d.playing.value)
        assertEquals(5.0, d.time.value, 0.0)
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
        d.fail("x")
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
        d.onBuffering()
        assertEquals(PlayStatus.LOADING, d.status.value)
        d.onPlaying()
        assertEquals(PlayStatus.READY, d.status.value)
        d.onPaused()
        d.onBuffering()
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
