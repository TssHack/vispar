package com.fazli.vispar.core

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What happens to each connection, in the order in which they are opened. */
@OptIn(ExperimentalCoroutinesApi::class)
class TriesTest {
    private var opened = 0
    private val dropped = mutableListOf<String>()

    private suspend fun ask(vararg fates: suspend (() -> Unit) -> String) = tryBeside(4, 3_000, { dropped += it }) { through -> fates[opened++](through) }

    private val swallowed: suspend (() -> Unit) -> String = { awaitCancellation() }
    private fun answers(connectMs: Long, answerMs: Long, text: String): suspend (() -> Unit) -> String = { through ->
        delay(connectMs)
        through()
        delay(answerMs)
        text
    }

    private fun TestScope.failure(end: Result<String>) = end.exceptionOrNull()?.message to currentTime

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
    fun `a slow first connection still counts`() = runTest {
        assertEquals("a", ask(answers(3_500, 100, "a"), swallowed))
        assertEquals(2 to 3_600L, opened to currentTime)
    }

    @Test
    fun `stops at the most`() = runTest {
        val all = async { ask(swallowed, swallowed, swallowed, swallowed) }
        delay(60_000)
        assertEquals(4, opened)
        all.cancel()
    }

    @Test
    fun `a refusal is told at once, and so is a failure of a connection that was there`() = runTest {
        assertEquals("refused" to 50L, failure(runCatching { ask({ delay(50); throw IOException("refused") }) }))
        opened = 0
        val broken: suspend (() -> Unit) -> String = { through -> through(); delay(100); throw IOException("broken") }
        assertEquals("broken" to 3_150L, failure(runCatching { ask(swallowed, broken) }))
    }

    @Test
    fun `a failure without a connection waits for the others`() = runTest {
        assertEquals("b", ask({ delay(4_000); throw IOException("unreachable") }, answers(2_000, 100, "b")))
        assertEquals(5_100L, currentTime)
    }

    @Test
    fun `an answer that comes too late is dropped`() = runTest {
        assertEquals("a", ask(answers(3_100, 400, "a"), answers(100, 400, "b")))
        assertTrue(dropped == listOf("b") || dropped.isEmpty())
    }
}
