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

private typealias Fate = suspend ((Sign) -> Unit) -> String

/** What happens to each connection, in the order in which they are opened. */
@OptIn(ExperimentalCoroutinesApi::class)
class TriesTest {
    /** For each connection, whether it was opened because another one had gone silent. */
    private val opened = mutableListOf<Boolean>()

    /** How many questions the server got. */
    private var asked = 0

    private suspend fun ask(vararg fates: Fate) = tryBeside(4, 3_000, 5_000) { silent, tell ->
        opened += silent
        fates[opened.lastIndex](tell)
    }

    private val swallowed: Fate = { awaitCancellation() }
    private val silent: Fate = { tell ->
        tell(Sign.CONNECTED)
        awaitCancellation()
    }

    private fun answers(connectMs: Long, answerMs: Long, text: String): Fate = { tell ->
        delay(connectMs)
        tell(Sign.CONNECTED)
        asked++
        delay(answerMs)
        text
    }

    private suspend fun failure(vararg fates: Fate) = runCatching { ask(*fates) }.exceptionOrNull()?.message

    @Test
    fun `one connection is enough when it works`() = runTest {
        assertEquals("a", ask(answers(2_900, 4_900, "a")))
        assertEquals(listOf(false) to 7_800L, opened to currentTime)
    }

    @Test
    fun `a swallowed connection gets another one beside it`() = runTest {
        assertEquals("b", ask(swallowed, answers(200, 300, "b")))
        assertEquals(listOf(false, false) to 3_500L, opened to currentTime)
    }

    @Test
    fun `one that goes silent gets a new one beside it`() = runTest {
        assertEquals("b", ask(silent, answers(200, 300, "b")))
        assertEquals(listOf(false, true) to 5_500L, opened to currentTime)
    }

    @Test
    fun `a slow file that keeps coming is left alone`() = runTest {
        val slow: Fate = { tell ->
            tell(Sign.CONNECTED)
            repeat(10) {
                delay(4_000)
                tell(Sign.HEARD)
            }
            "a"
        }
        assertEquals("a", ask(slow))
        assertEquals(1 to 40_000L, opened.size to currentTime)
    }

    @Test
    fun `a slow server may still answer the first question`() = runTest {
        assertEquals("a", ask(answers(100, 7_000, "a"), answers(100, 7_000, "b")))
        assertEquals(listOf(2L, 2L, 7_100L), listOf(opened.size.toLong(), asked.toLong(), currentTime))
    }

    @Test
    fun `where every connection is slow the server is asked once`() = runTest {
        assertEquals("a", ask(answers(7_000, 4_000, "a"), answers(7_000, 100, "b"), answers(7_000, 100, "c")))
        assertEquals(listOf(3L, 1L, 11_000L), listOf(opened.size.toLong(), asked.toLong(), currentTime))
    }

    @Test
    fun `stops at the most`() = runTest {
        val all = async { ask(swallowed, silent, swallowed, silent) }
        delay(60_000)
        assertEquals(4, opened.size)
        all.cancel()
    }

    @Test
    fun `a connection that is lost gets another one beside it`() = runTest {
        // The call goes on by itself, and its new connection is swallowed.
        val lost: Fate = { tell ->
            tell(Sign.CONNECTED)
            delay(4_000)
            tell(Sign.LOST)
            awaitCancellation()
        }
        assertEquals("b", ask(lost, answers(200, 300, "b")))
        assertEquals(listOf(false, false) to 7_500L, opened to currentTime)
    }

    @Test
    fun `a refusal is told at once`() = runTest {
        assertEquals("refused", failure({ delay(50); throw IOException("refused") }))
        assertEquals(50L, currentTime)
    }

    @Test
    fun `a failure of the connection that was there counts`() = runTest {
        assertEquals("broken", failure(swallowed, { tell -> tell(Sign.CONNECTED); delay(100); throw IOException("broken") }))
        assertEquals(3_100L, currentTime)
    }

    @Test
    fun `a failure without a connection waits for the others`() = runTest {
        assertEquals("b", ask({ delay(4_000); throw IOException("unreachable") }, answers(2_000, 100, "b")))
        assertEquals(5_100L, currentTime)
    }
}
