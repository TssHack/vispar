package com.fazli.vispar.core

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SubtitleSessionTest {
    /** A decoder that does as it is told and says so, and picks the default track of the file by itself. */
    private class Film : Playback {
        lateinit var decoder: Decoder
        private var text = emptyList<EngineTrack>()
        override fun play() = Unit
        override fun pause() = Unit
        override fun seek(seconds: Double) = Unit
        override fun rate(rate: Double) = Unit
        override fun volume(volume: Double, muted: Boolean) = Unit
        override fun audio(id: String) = Unit
        override fun subtitle(id: String?) = tell(text.map { it.copy(selected = it.id == id) })

        fun tell(tracks: List<EngineTrack>) {
            text = tracks
            decoder.onTracks(listOf(EngineTrack("a", "", "en", true)), tracks)
        }

        val drawn get() = text.find { it.selected }?.id
    }

    private val film = Film().apply { decoder = Decoder(this) }
    private val lines = listOf(Cue(1.0, 2.0, listOf("سلام")))
    private val files = mutableMapOf<String, List<Cue>>()
    private val asked = mutableListOf<String>()
    private var stored = SubtitleChoice()

    /** The first file of the shared cases: one text track with the language `per`. */
    private val mkv: ByteArray = Json.parseToJsonElement(javaClass.getResource("/golden/subtitles.json")!!.readText()).jsonArray
        .first { it.jsonObject.getValue("fn").jsonPrimitive.content == "readMkv" }
        .jsonObject.getValue("args").jsonArray[0].jsonPrimitive.content.let { java.util.Base64.getDecoder().decode(it) }
    private val readable: ReadRange = { first, last -> mkv.copyOfRange(first.toInt(), minOf(last + 1, mkv.size.toLong()).toInt()) }
    private val refused: ReadRange = { _, _ -> throw RangeRefused(200) }

    private val english = EngineTrack("s1", "English", "eng", false)
    private val persian = EngineTrack("s2", "Farsi", "per", false)

    private fun TestScope.session(url: String = "https://a.test/Movie.mkv", read: ReadRange = refused, settings: Settings = Settings()) = SubtitleSession(
        // Everything runs at once, as on the main thread of the app.
        TestScope(UnconfinedTestDispatcher(testScheduler)),
        Source(1, "1080p", "mkv", url), film.decoder, settings, stored, { stored = it(stored) },
        { asked += it; files[it] }, read,
    )

    private val SubtitleSession.now get() = view.value

    @Test fun `an MKV shows its own track, and the decoder draws none`() = runTest {
        val s = session(read = readable)
        film.tell(listOf(persian.copy(selected = true)))
        advanceTimeBy(1000)
        assertEquals("mkv:3", s.now.active)
        assertEquals(6, s.now.cues.list.size)
        assertEquals(SubtitleStatus.READY, s.now.status)
        assertNull(film.drawn)
        assertEquals(emptyList<String>(), asked)
        s.close()
    }

    @Test fun `without a readable MKV the decoder draws the Persian track, even if it is told last`() = runTest {
        val s = session()
        film.tell(listOf(english.copy(selected = true)))
        advanceTimeBy(200)
        film.tell(listOf(english.copy(selected = true), persian))
        advanceTimeBy(1000)
        assertEquals("s2", film.drawn)
        assertEquals("s2", s.now.active)
        assertEquals(SubtitleStatus.READY, s.now.status)
        assertEquals(emptyList<String>(), asked)
        s.close()
    }

    @Test fun `the language of this title is found, however the decoder writes it`() = runTest {
        stored = SubtitleChoice(language = "eng")
        val s = session()
        film.tell(listOf(persian, english.copy(language = "en")))
        advanceTimeBy(1000)
        assertEquals("s1", film.drawn)
        s.close()
    }

    @Test fun `a film without tracks gets the file beside it`() = runTest {
        files["https://a.test/Movie.srt"] = lines
        val s = session("https://a.test/Movie.mp4")
        film.decoder.onPlaying()
        assertEquals(emptyList<String>(), asked)
        advanceTimeBy(1000)
        assertEquals(listOf("https://a.test/Movie.fa.srt", "https://a.test/Movie.srt"), asked)
        assertEquals("https://a.test/Movie.srt", s.now.file)
        assertTrue(s.now.on)
        assertEquals(SubtitleChoice(), stored)
        s.close()
    }

    @Test fun `nothing beside it either`() = runTest {
        val s = session("https://a.test/Movie.mp4")
        // The decoder says nothing at all.
        advanceTimeBy(7900)
        assertEquals(emptyList<String>(), asked)
        advanceTimeBy(200)
        assertEquals(2, asked.size)
        assertEquals(SubtitleStatus.MISSING, s.now.status)
        s.close()
    }

    @Test fun `off for this title keeps the default track of the file away, also when it comes late`() = runTest {
        stored = SubtitleChoice(off = true)
        val s = session(read = readable)
        film.tell(listOf(english))
        advanceTimeBy(9000)
        film.tell(listOf(english, persian.copy(selected = true)))
        assertNull(film.drawn)
        assertFalse(s.now.on)
        assertEquals(SubtitleStatus.DISABLED, s.now.status)
        assertEquals(emptyList<String>(), asked)
        s.turnOn()
        advanceTimeBy(1000)
        assertEquals("mkv:3", s.now.active)
        assertEquals(false, stored.off)
        s.turnOff()
        assertFalse(s.now.on)
        assertEquals(true, stored.off)
        // The decoder's own list is there to pick from.
        assertEquals(listOf("s1", "s2"), s.now.tracks.map { it.id })
        s.close()
    }

    @Test fun `off in the settings loads nothing`() = runTest {
        val s = session(read = readable, settings = Settings(subtitlesEnabled = false))
        film.tell(listOf(persian.copy(selected = true)))
        advanceTimeBy(9000)
        assertNull(film.drawn)
        assertEquals(SubtitleStatus.DISABLED, s.now.status)
        assertEquals(emptyList<String>(), asked)
        s.close()
    }

    @Test fun `a saved link is used once, and one that is dead gives way to the film's own`() = runTest {
        stored = SubtitleChoice(url = "https://a.test/mine.srt")
        files["https://a.test/mine.srt"] = lines
        val s = session(read = readable)
        film.tell(listOf(persian.copy(selected = true)))
        advanceTimeBy(9000)
        assertEquals(listOf("https://a.test/mine.srt"), asked)
        assertEquals("https://a.test/mine.srt", s.now.file)
        assertNull(film.drawn)
        s.close()

        files.clear()
        val again = session(read = readable)
        advanceTimeBy(1000)
        assertEquals("mkv:3", again.now.active)
        // It may be back next time.
        assertEquals("https://a.test/mine.srt", stored.url)
        again.close()
    }

    @Test fun `a link that comes late does not replace what was chosen meanwhile`() = runTest {
        val slow = CompletableDeferred<List<Cue>>()
        val s = SubtitleSession(
            TestScope(UnconfinedTestDispatcher(testScheduler)), Source(1, "", "", "https://a.test/Movie.mp4"), film.decoder, Settings(), stored, { stored = it(stored) }, { slow.await() }, refused,
        )
        film.tell(listOf(english, persian))
        advanceTimeBy(1000)
        var read: Boolean? = null
        launch(UnconfinedTestDispatcher(testScheduler)) { read = s.open("https://a.test/mine.srt") }
        assertEquals(SubtitleStatus.LOADING, s.now.status)
        s.select(s.now.tracks[0])
        slow.complete(lines)
        assertEquals(false, read)
        assertEquals("s1", film.drawn)
        assertNull(s.now.file)
        assertEquals("eng", stored.language)
        assertNull(stored.url)
        s.close()
    }

    @Test fun `a pasted link replaces the film's own track and stays`() = runTest {
        files["https://a.test/mine.srt"] = lines
        val s = session(read = readable)
        advanceTimeBy(1000)
        assertTrue(s.open("https://a.test/mine.srt"))
        assertNull(s.now.active)
        assertEquals(lines, s.now.cues.list)
        assertEquals("https://a.test/mine.srt", stored.url)
        assertEquals(1, asked.size)
        // One that cannot be read changes nothing.
        assertFalse(s.open("https://a.test/page.html"))
        assertEquals(lines, s.now.cues.list)
        assertEquals("https://a.test/mine.srt", stored.url)
        s.close()
    }

    @Test fun `the shift is kept for the title, in quarters of a second`() = runTest {
        stored = SubtitleChoice(offsetMs = -500.0)
        val s = session("https://a.test/Movie.mp4")
        assertEquals(-500, s.now.shiftMs)
        s.shift(s.now.shiftMs + 700)
        assertEquals(250, s.now.shiftMs)
        s.shift(99_000)
        assertEquals(30_000.0, stored.offsetMs!!, 0.0)
        s.close()
    }

    @Test fun `a stalled answer of the server does not end the reading`() = runTest {
        var calls = 0
        val flaky: ReadRange = { first, last -> if (++calls == 1) throw IOException("timeout") else readable(first, last) }
        val s = session(read = retrying(flaky))
        advanceTimeBy(1400)
        assertNull(s.now.active)
        advanceTimeBy(200)
        assertEquals("mkv:3", s.now.active)
        s.close()
    }
}
