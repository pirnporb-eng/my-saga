package dev.caraalink.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPaceTest {
    private val room = CarSession.pullRoom(isVideo = true)

    /** 60 pictures a second against a car that takes [carFps]. Returns the longest line and the pictures shown in the last second. */
    private fun play(pace: VideoPace, carFps: Int, seconds: Int = 20): Pair<Int, Int> {
        var line = 0
        var longest = 0
        var shown = 0
        val inEncoder = ArrayDeque(List(4) { false }) // skipping starts late: these are already being encoded
        for (ms in 0 until seconds * 1000) {
            if (ms * 60 / 1000 != (ms + 1) * 60 / 1000) {
                inEncoder.addLast(!pace.isSkipping)
                if (inEncoder.removeFirst()) line++
                pace.update(line, true, ms.toLong())
            }
            if (ms * carFps / 1000 != (ms + 1) * carFps / 1000 && line > 0) {
                line--
                pace.update(line, true, ms.toLong())
                if (ms >= (seconds - 1) * 1000) shown++
            }
            longest = maxOf(longest, line)
        }
        return longest to shown
    }

    @Test fun `a slow car still gets every picture that was encoded`() {
        for (carFps in listOf(10, 25, 35, 45, 55)) {
            val (longest, shown) = play(VideoPace(16_000_000), carFps)
            assertTrue("$carFps: $longest waiting", longest < room)
            assertTrue("$carFps: $shown shown", shown >= carFps * 8 / 10)
        }
    }

    @Test fun `a slow car gets smaller pictures and a fast one keeps the good ones`() {
        val slow = VideoPace(16_000_000).also { play(it, carFps = 35) }
        assertEquals(3_000_000, slow.bitRate)
        val fast = VideoPace(16_000_000).also { play(it, carFps = 75) }
        assertEquals(8_000_000, fast.bitRate)
        assertFalse(fast.isSkipping)
    }

    @Test fun `Android Auto is never skipped here and gets its full bit rate back`() {
        val pace = VideoPace(12_000_000).also { play(it, carFps = 10) }
        pace.update(20, isVideo = true, nowMs = 30_000)
        assertTrue(pace.isSkipping)
        pace.update(20, isVideo = false, nowMs = 30_010)
        assertFalse(pace.isSkipping)
        assertEquals(12_000_000, pace.bitRate)
    }

    @Test fun `a car that asks for less than the video limit keeps its own rate`() {
        assertEquals(2_000_000, VideoPace(2_000_000).also { play(it, carFps = 10) }.bitRate)
    }
}
