package com.fazli.vispar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {
    private val start = Pages()
    private fun Pages.shape() = stack.map {
        when (it) {
            is Page.Tabs -> it.tab.name
            is Page.Title -> "${it.kind.key}${it.title}"
            is Page.Player -> "play${it.title}/${it.episode}"
        }
    }

    @Test
    fun `back leads to the home tab and then out of the app`() {
        val series = start.select(0, Tab.SERIES)
        assertTrue(series.canGoBack)
        assertEquals(start, series.back())
        assertFalse(start.canGoBack)
        assertSame(start, start.back())
    }

    @Test
    fun `titles lie on top of each other and on the tab they were opened from`() {
        val pages = start.select(0, Tab.SERIES).open(ContentType.SERIE, 5).open(ContentType.SERIE, 6)
        assertEquals(listOf("SERIES", "serie5", "serie6"), pages.shape())
        assertEquals(listOf("SERIES"), pages.back().back().shape())
    }

    @Test
    fun `a second tap opens nothing, but a film and a series can have one number`() {
        val once = start.open(ContentType.MOVIE, 5)
        assertSame(once, once.open(ContentType.MOVIE, 5))
        assertEquals(3, once.open(ContentType.SERIE, 5).stack.size)
    }

    @Test
    fun `the next episode takes the place of the one before, and back leads to the series`() {
        val what = PlayContext(ContentType.SERIE, 5, "Dark", 0, 1)
        val first = start.open(ContentType.SERIE, 5).play(what, Source(7, "720p", "mkv", "https://a.test/2.mkv"))
        assertEquals("https://a.test/2.mkv", (first.top as Page.Player).url)
        val next = first.play(what.copy(episode = 2), episodeId = 9)
        assertEquals(listOf("HOME", "serie5", "play5/2"), next.shape())
        assertEquals(first.top.id, next.top.id)
        assertEquals(null, (next.top as Page.Player).url)
        assertEquals(listOf("HOME", "serie5"), next.back().shape())
        // Android may end the app behind the player.
        assertEquals(next, StoreJson.decodeFromString(Pages.serializer(), StoreJson.encodeToString(Pages.serializer(), next)))
    }

    @Test
    fun `links lead to a title or a file, and other text nowhere`() {
        fun follow(vararg path: String, query: Map<String, String> = emptyMap()) = start.follow(path.toList(), query::get)
        assertEquals(listOf("HOME", "movie5"), follow("movie", "5")?.shape())
        assertEquals(listOf("HOME", "serie5"), follow("series", "5")?.shape())
        assertEquals(listOf("SERIES"), follow("series")?.shape())
        assertEquals(Page.Tabs(0, Tab.MOVIES, "درام"), follow("movies", query = mapOf("genre" to "درام"))?.top)
        assertEquals(listOf("SETTINGS"), follow("settings")?.shape())
        assertEquals(Page.Tabs(0, Tab.SEARCH), follow("search")?.top)
        assertEquals(Page.Tabs(0, Tab.SEARCH, "dune"), follow("search", query = mapOf("q" to "dune"))?.top)
        assertEquals(start.search("dune"), start.search("x").search("dune"))
        assertEquals(listOf("HOME", "movie5", "HOME"), start.open(ContentType.MOVIE, 5).follow(listOf("")) { null }?.shape())
        val url = "https://a.test/1.mp4"
        assertEquals(Page.Player(1, ContentType.MOVIE, 0, "Smoke", url = url), follow("player", query = mapOf("url" to url, "title" to "Smoke"))?.top)
        assertEquals(
            Page.Player(1, ContentType.SERIE, 5, "Dark", 0, 2, 9),
            follow("player", query = mapOf("type" to "serie", "id" to "5", "s" to "0", "e" to "2", "ep" to "9", "title" to "Dark"))?.top,
        )
        for (nowhere in listOf(follow(), follow("movie"), follow("movie", "x"), follow("other", "5"), follow("player"))) assertEquals(null, nowhere)
        assertEquals(null, follow("player", query = mapOf("url" to "file:///data/data/com.fazli.vispar/databases/RKStorage")))
    }

    @Test
    fun `a genre of a title opens its list on top, and back leads home and then to the title`() {
        val list = start.open(ContentType.SERIE, 5).genre(ContentType.SERIE, "درام")
        assertEquals(listOf("HOME", "serie5", "SERIES"), list.shape())
        assertEquals("درام", (list.top as Page.Tabs).asked)
        assertEquals(listOf("HOME", "serie5", "HOME"), list.back().shape())
        assertEquals(listOf("HOME", "serie5"), list.back().back().shape())
    }

    @Test
    fun `a genre of the home tab stays on the same tabs and is handed over once`() {
        val list = start.genre(ContentType.MOVIE, "درام")
        assertEquals(listOf("MOVIES"), list.shape())
        assertEquals(0, list.top.id)
        assertEquals(null, (list.taken(0).top as Page.Tabs).asked)
        // Left before the list took it: it does not come back later.
        assertEquals(null, (list.back().top as Page.Tabs).asked)
    }

    @Test
    fun `no two pages ever share a number, or one would get the state of the other`() {
        val first = start.open(ContentType.MOVIE, 5)
        val second = first.back().open(ContentType.MOVIE, 6)
        assertNotEquals(first.top.id, second.top.id)
        val home = second.home()
        assertEquals(listOf("HOME", "HOME"), home.shape())
        assertTrue(home.top.id > second.top.id)
    }

    @Test
    fun `the pages survive being written down`() {
        val pages = start.open(ContentType.MOVIE, 5, "هامون").genre(ContentType.MOVIE, "درام")
        val text = StoreJson.encodeToString(Pages.serializer(), pages)
        assertEquals(pages, StoreJson.decodeFromString(Pages.serializer(), text))
        assertEquals(TitleKey(ContentType.MOVIE, 5, "هامون"), (pages.back().back().top as Page.Title).key)
    }
}
