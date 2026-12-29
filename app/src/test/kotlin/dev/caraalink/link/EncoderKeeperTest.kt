package dev.caraalink.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EncoderKeeperTest {
    private val stopped = mutableListOf<String>()
    private val ready = mutableListOf<String>()
    private val waits = mutableListOf<Long>()
    private val tries = ArrayDeque<() -> Unit>()
    private val keeper = EncoderKeeper<String>({ stopped += it }, { wait, again -> waits += wait; tries += again }, {})
    private var started = 0

    private fun failing(times: Int, name: String): () -> String = { if (++started <= times) error("busy") else name }

    @Test fun `a failed start is tried again until the picture is back`() {
        keeper.replace(listOf({ "old" })) { ready += it }
        keeper.replace(listOf(failing(2, "new"))) { ready += it }
        assertEquals(listOf("old"), stopped)
        assertNull(keeper.current) // never the stopped one
        assertTrue(keeper.isTrying)

        tries.removeFirst()()
        tries.removeFirst()()
        assertEquals("new", keeper.current)
        assertEquals(listOf("old", "new"), ready)
        assertFalse(keeper.isTrying)
        assertTrue(tries.isEmpty())
    }

    @Test fun `the second way is used when the first is refused`() {
        keeper.replace(listOf({ error("bit rate too high") }, { "plain" })) { ready += it }
        assertEquals("plain", keeper.current)
        assertTrue(tries.isEmpty())
    }

    @Test fun `it stops trying after a while, and starts over when the car asks again`() {
        keeper.replace(listOf(failing(99, "never"))) { ready += it }
        while (tries.isNotEmpty()) tries.removeFirst()()
        assertEquals(EncoderKeeper.WAITS_MS, waits)
        assertFalse(keeper.isTrying)

        keeper.replace(listOf({ "new" })) { ready += it }
        assertEquals("new", keeper.current)
    }

    @Test fun `an old try does nothing after a newer request`() {
        keeper.replace(listOf(failing(1, "first"))) { ready += it }
        keeper.replace(listOf({ "second" })) { ready += it }
        tries.removeFirst()()
        assertEquals("second", keeper.current)
        assertEquals(listOf("second"), ready)
    }

    @Test fun `nothing is made after the cable is out`() {
        keeper.replace(listOf(failing(1, "late"))) { ready += it }
        keeper.close()
        tries.removeFirst()()
        keeper.replace(listOf({ "later" })) { ready += it }
        assertNull(keeper.current)
        assertTrue(ready.isEmpty())
    }
}
