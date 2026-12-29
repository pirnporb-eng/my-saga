package dev.caraalink.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoRoomTest {
    /** Frames that pile up while the car asks for nothing. */
    private fun waiting(fps: Int, stopMs: Int) = fps * stopMs / 1000

    @Test fun `a short hiccup of the car does not freeze a video`() {
        assertTrue(waiting(fps = 60, stopMs = 300) < CarSession.pullRoom(isVideo = true))
        assertTrue(CarSession.pushLagMs(isVideo = true) > 300)
        assertTrue("before, it did", waiting(fps = 60, stopMs = 300) > CarSession.pullRoom(isVideo = false))
    }

    @Test fun `Android Auto keeps its short line, so touch stays quick`() {
        assertEquals(4, CarSession.pullRoom(isVideo = false))
        assertEquals(150L, CarSession.pushLagMs(isVideo = false))
    }
}
