package com.fazli.vispar.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashTest {
    @Test
    fun `the first cause is named, with a few lines`() {
        val lines = describeCrash(RuntimeException("outer", IllegalStateException("  inner  ")), "2.8.0", "android 13, Pixel").lines()
        assertEquals(listOf("Vispar 2.8.0 (android 13, Pixel)", "java.lang.IllegalStateException: inner", ""), lines.take(3))
        assertEquals(8, lines.drop(3).size)
        assertTrue(lines.drop(3).all { it.startsWith("at ") })
    }

    @Test
    fun `nothing to say is said, and a long message is cut`() {
        val bare = RuntimeException().apply { stackTrace = emptyArray() }
        assertEquals("Vispar 1 (x)\njava.lang.RuntimeException: (no message)", describeCrash(bare, "1", "x"))
        assertEquals(600, describeCrash(RuntimeException("a".repeat(900)), "1", "x").lines()[1].count { it == 'a' } - "java.lang.RuntimeException".count { it == 'a' })
    }
}
