package com.fazli.vispar.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The viewer's library lives in this store: these are the ways it could be lost. */
@OptIn(ExperimentalCoroutinesApi::class)
class StoredTest {
    private class Memory(var data: MutableMap<String, String> = mutableMapOf()) : KeyValueStore {
        var readable = true
        var writable = true
        var writes = 0
        override suspend fun get(key: String): String? = if (readable) data[key] else error("disk")
        override suspend fun set(key: String, value: String) {
            if (!writable) error("full")
            writes++
            data[key] = value
        }
    }

    private fun TestScope.list(store: Memory) =
        Stored("k", emptyList<String>(), store, this, { json -> (json as? JsonArray).orEmpty().map { it.text() } }, { v, _ -> StoreJson.encodeToJsonElement(v) })

    @Test
    fun `a change made before reading is applied on top of what was saved`() = runTest {
        val store = Memory(mutableMapOf("k" to """["old"]"""))
        val s = list(store)
        s.update { it + "new" }
        assertEquals(listOf("new"), s.value.value)
        assertTrue(s.load())
        assertEquals(listOf("old", "new"), s.value.value)
        advanceUntilIdle()
        assertEquals("""["old","new"]""", store.data["k"])
    }

    @Test
    fun `what cannot be read is never written over`() = runTest {
        val store = Memory(mutableMapOf("k" to """["old"]""")).apply { readable = false }
        val s = list(store)
        assertFalse(s.load())
        s.update { it + "new" }
        advanceUntilIdle()
        assertEquals("""["old"]""", store.data["k"])
        store.readable = true
        s.update { it + "newer" }
        advanceUntilIdle()
        assertEquals("""["old","new","newer"]""", store.data["k"])
    }

    @Test
    fun `damaged text is copied before anything replaces it`() = runTest {
        val store = Memory(mutableMapOf("k" to """["ol"""))
        val s = list(store)
        s.update { it + "new" }
        advanceUntilIdle()
        assertEquals("""["ol""", store.data["k.damaged"])
        assertEquals("""["new"]""", store.data["k"])
    }

    @Test
    fun `damaged text stays when it cannot be copied`() = runTest {
        val store = Memory(mutableMapOf("k" to "{")).apply { writable = false }
        val s = list(store)
        s.update { it + "new" }
        advanceUntilIdle()
        assertEquals("{", store.data["k"])
        assertNull(store.data["k.damaged"])
    }

    @Test
    fun `changes in a row are written once, and flush does not wait`() = runTest {
        val store = Memory()
        val s = list(store)
        repeat(5) { n -> s.update { it + "$n" } }
        advanceTimeBy(100)
        assertEquals(0, store.writes)
        s.flush()
        assertEquals(1, store.writes)
        assertEquals("""["0","1","2","3","4"]""", store.data["k"])
        s.flush()
        advanceUntilIdle()
        assertEquals(1, store.writes)
    }

    @Test
    fun `settings keep the fields of other versions`() = runTest {
        val store = Memory(mutableMapOf("s" to """{"accent":"teal","fromTheFuture":[1],"home":{"genres":false}}"""))
        val s = Stored("s", Settings(), store, this, ::readSettings, ::writeSettings)
        s.load()
        s.update { it.copy(digits = "en") }
        advanceUntilIdle()
        val saved = StoreJson.parseToJsonElement(store.data.getValue("s")).jsonObject
        assertEquals("[1]", saved["fromTheFuture"].toString())
        assertEquals(Settings(accent = "teal", digits = "en", home = HomeSections(genres = false)), readSettings(saved))
    }

    @Test
    fun `one odd entry does not cost the library`() {
        val poster = """{"id":1,"type":"movie","title":"x"}"""
        val library = readLibrary(
            StoreJson.parseToJsonElement(
                """{"favorites":[5,{"poster":null},{"poster":$poster,"addedAt":"x"}],"progress":{"a":null,"movie:1":{"poster":$poster,"position":"9","duration":100},"b":{"poster":{"id":2}}}}""",
            ),
        )
        assertEquals(listOf(1L), library.favorites.map { it.poster.id })
        assertEquals(setOf("movie:1"), library.progress.keys)
        assertEquals(9.0, library.progress.getValue("movie:1").position, 0.0)
        assertEquals(Library(), readLibrary(JsonObject(emptyMap())))
        assertEquals(Library(), readLibrary(null))
    }
}
