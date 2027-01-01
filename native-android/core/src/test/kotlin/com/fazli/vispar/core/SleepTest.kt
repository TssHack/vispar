package com.fazli.vispar.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTest {
    @Test
    fun `counts the minutes that have begun`() {
        val sleep = Sleep.after(15, now = 1_000)
        assertEquals(901_000L, sleep.at)
        assertEquals(listOf(15, 15, 14, 1, 1, 1), listOf(1_000L, 60_999L, 61_000L, 841_000L, 900_999L, 950_000L).map(sleep::left))
    }
}
