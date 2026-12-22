package com.fazli.vispar.core

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchCatalogTest {
    private fun film(id: Long, title: String) = Poster(id, ContentType.MOVIE, title, "", 0, 0.0, 0.0, null, "", "", emptyList(), emptyList(), emptyList())

    @Test
    fun `other spellings are asked for when the first finds nothing, and noise is left out`() = runTest {
        val asked = mutableListOf<Pair<String, Boolean>>()
        val found = searchCatalog("Hit Man", { emptyList() }) { text, extra ->
            asked += text to extra
            if (text == "HitMan") listOf(film(1, "Hitman"), film(2, "The White Man")) else emptyList()
        }
        assertEquals("Hit Man" to false, asked[0])
        assertTrue("HitMan" to true in asked)
        assertEquals(listOf(1L), found.map { it.id })
    }

    @Test
    fun `a further search that fails or never answers costs at most three seconds`() = runTest {
        val found = searchCatalog("hit man", { listOf(film(7, "Hit Man")) }) { text, _ ->
            when (text) {
                "hit man" -> listOf(film(1, "Something else"))
                "hitman" -> throw IllegalStateException()
                else -> awaitCancellation()
            }
        }
        // What the app already knew comes along.
        assertEquals(listOf(7L, 1L), found.map { it.id })
        assertEquals(FALLBACK_TIMEOUT_MS, currentTime)
    }

    @Test
    fun `a failure of the first search is a failure`() {
        assertThrows(IllegalStateException::class.java) { runTest { searchCatalog("matrix", { emptyList() }) { _, _ -> throw IllegalStateException() } } }
    }

    @Test
    fun `the answer is waited for from the first letter that counts`() {
        assertTrue(searchWaiting("matrix", "", true))
        assertTrue(searchWaiting("matrix", "matri", false))
        assertFalse(searchWaiting(" matrix ", "matrix", false))
        assertFalse(searchWaiting("m", "matrix", true))
    }

    @Test
    fun `capitals and Arabic letters make no other search`() {
        assertEquals(SearchText("Matrix "), SearchText("matrix"))
        assertEquals(SearchText("كيك").hashCode(), SearchText("کیک").hashCode())
    }
}
