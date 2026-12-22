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
    fun `a genre of a title opens its list on top, and back leads home and then to the title`() {
        val list = start.open(ContentType.SERIE, 5).genre(ContentType.SERIE, "درام")
        assertEquals(listOf("HOME", "serie5", "SERIES"), list.shape())
        assertEquals("درام", (list.top as Page.Tabs).genre)
        assertEquals(listOf("HOME", "serie5", "HOME"), list.back().shape())
        assertEquals(listOf("HOME", "serie5"), list.back().back().shape())
    }

    @Test
    fun `a genre of the home tab stays on the same tabs and is handed over once`() {
        val list = start.genre(ContentType.MOVIE, "درام")
        assertEquals(listOf("MOVIES"), list.shape())
        assertEquals(0, list.top.id)
        assertEquals(null, (list.genreTaken(0).top as Page.Tabs).genre)
        // Left before the list took it: it does not come back later.
        assertEquals(null, (list.back().top as Page.Tabs).genre)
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
