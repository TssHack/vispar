package com.fazli.vispar.core

import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MkvTest {
    private fun bytes(vararg b: Int) = b.map { it.toByte() }.toByteArray()

    /** The first file of the shared cases, with seven lines. */
    private val file: ByteArray = Json.parseToJsonElement(javaClass.getResource("/golden/subtitles.json")!!.readText()).jsonArray
        .first { it.jsonObject.getValue("fn").jsonPrimitive.content == "readMkv" }
        .jsonObject.getValue("args").jsonArray[0].jsonPrimitive.content.let { java.util.Base64.getDecoder().decode(it) }

    private val read: ReadRange = { first, last -> file.copyOfRange(first.toInt(), minOf(last + 1, file.size.toLong()).toInt()) }

    @Test fun `sizes of large files`() {
        assertEquals(0x33456789L, readVint(bytes(0x01, 0, 0, 0, 0x33, 0x45, 0x67, 0x89), 0)!!.value)
        assertEquals(4294967296L, readVint(bytes(0x09, 0, 0, 0, 0), 0)!!.value)
        assertEquals(UNKNOWN_SIZE, readVint(bytes(0x01, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF, 0xFF), 0)!!.value)
        assertNull(readVint(bytes(0x01, 0), 0))
    }

    @Test fun `a block of another track is not a line`() = assertNull(mkvBlock(bytes(0xA3, 0x88, 0x81, 0, 0, 0x80, 1, 2, 3, 4), 3))

    @Test fun `a line lost to a failed request is read again, and one that never comes is left out`() = runTest {
        val index = readMkvIndex(read)
        val all = readMkvTrack(read, index, index.tracks[0])
        fun place(n: Int) = index.cues.getValue(3)[n].let { index.segmentStart + it.cluster + 5 + it.relative }
        val failures = mutableMapOf<Long, Int>()
        val flaky: ReadRange = { first, last ->
            delay(10)
            val times = failures.merge(first, 1, Int::plus)!!
            if (first == place(1) && times == 1 || first == place(2)) throw IOException("timeout")
            read(first, last)
        }
        val lines = readMkvTrack(flaky, index, index.tracks[0]).map { it.lines }
        assertEquals(all.map { it.lines }.filterIndexed { i, _ -> i != 2 }, lines)
    }

    @Test fun `asks again after a failure, with a longer pause each time`() = runTest {
        var calls = 0
        val answer = retrying({ _, _ -> if (++calls < 3) throw IOException("timeout") else bytes(1) })(0, 1)
        assertArrayEquals(bytes(1), answer)
        assertEquals(1500L + 3000L, currentTime)
        calls = -9
        try {
            retrying({ _, _ -> if (++calls < 3) throw IOException("timeout") else bytes(1) })(0, 1)
            fail("it was down")
        } catch (e: IOException) {
            assertEquals(-6, calls)
        }
    }

    @Test fun `a server without ranges is asked once`() = runTest {
        var calls = 0
        try {
            retrying({ _, _ -> calls++; throw RangeRefused(200) })(0, 1)
            fail("it was refused")
        } catch (e: IOException) {
            assertTrue("range" in e.message.orEmpty())
        }
        assertEquals(1, calls)
    }
}
