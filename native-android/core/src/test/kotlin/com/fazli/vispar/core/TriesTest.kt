package com.fazli.vispar.core

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private typealias Fate = suspend ((Boolean) -> Unit) -> String

/** What happens to each connection, in the order in which they are opened. */
@OptIn(ExperimentalCoroutinesApi::class)
class TriesTest {
    private var opened = 0

    /** How many questions the server got. */
    private var asked = 0

    private suspend fun ask(vararg fates: Fate) = tryBeside(4, 3_000, {}) { connected -> fates[opened++](connected) }

    private val swallowed: Fate = { awaitCancellation() }
    private fun answers(connectMs: Long, answerMs: Long, text: String): Fate = { connected ->
        delay(connectMs)
        connected(true)
        asked++
        delay(answerMs)
        text
    }

    private suspend fun failure(vararg fates: Fate) = runCatching { ask(*fates) }.exceptionOrNull()?.message

    @Test
    fun `one connection is enough when it works, however slow the answer`() = runTest {
        assertEquals("a", ask(answers(200, 25_000, "a")))
        assertEquals(1 to 25_200L, opened to currentTime)
    }

    @Test
    fun `a swallowed connection gets another one beside it`() = runTest {
        assertEquals("b", ask(swallowed, answers(200, 300, "b")))
        assertEquals(2 to 3_500L, opened to currentTime)
    }

    @Test
    fun `where every connection is slow the server is asked once`() = runTest {
        assertEquals("a", ask(answers(7_000, 9_000, "a"), answers(7_000, 100, "b"), answers(7_000, 100, "c")))
        assertEquals(listOf(3L, 1L, 16_000L), listOf(opened.toLong(), asked.toLong(), currentTime))
    }

    @Test
    fun `stops at the most`() = runTest {
        val all = async { ask(swallowed, swallowed, swallowed, swallowed) }
        delay(60_000)
        assertEquals(4, opened)
        all.cancel()
    }

    @Test
    fun `a connection that is lost gets another one beside it`() = runTest {
        // A shared one that was dead: the call goes on by itself, and its new connection is swallowed.
        val dead: Fate = { connected ->
            connected(true)
            delay(12_000)
            connected(false)
            awaitCancellation()
        }
        assertEquals("b", ask(dead, answers(200, 300, "b")))
        assertEquals(2 to 15_500L, opened to currentTime)
    }

    @Test
    fun `a refusal is told at once`() = runTest {
        assertEquals("refused", failure({ delay(50); throw IOException("refused") }))
        assertEquals(50L, currentTime)
    }

    @Test
    fun `a failure of the connection that was there counts`() = runTest {
        assertEquals("broken", failure(swallowed, { connected -> connected(true); delay(100); throw IOException("broken") }))
        assertEquals(3_100L, currentTime)
    }

    @Test
    fun `a failure without a connection waits for the others`() = runTest {
        assertEquals("b", ask({ delay(4_000); throw IOException("unreachable") }, answers(2_000, 100, "b")))
        assertEquals(5_100L, currentTime)
    }

    @Test
    fun `an answer that comes too late is dropped`() = runTest {
        val dropped = mutableListOf<String>()
        // Both answers come in the same moment.
        val fates = listOf<Fate>({ delay(3_500); "a" }, { delay(500); "b" })
        assertEquals("a", tryBeside(4, 3_000, { dropped += it }) { connected -> fates[opened++](connected) })
        assertEquals(listOf("b"), dropped)
    }
}
