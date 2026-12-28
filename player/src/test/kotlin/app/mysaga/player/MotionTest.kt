package app.mysaga.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {

    private fun after(seconds: Float, frames: Int, startSpeed: Float = 0f): Float {
        val spring = Spring()
        spring.start(0f, 1f, startSpeed)
        repeat(frames) { spring.step(seconds / frames) }
        return spring.value
    }

    @Test
    fun `a slow screen shows the same motion as a fast one`() {
        assertEquals(after(0.2f, frames = 60), after(0.2f, frames = 4), 0.001f)
    }

    @Test
    fun `it arrives exactly, within a second`() {
        val spring = Spring()
        spring.start(0f, 1f, 0f)
        var frames = 0
        while (!spring.step(1f / 60)) frames++
        assertTrue("took $frames frames", frames < 60)
        assertEquals(1f, spring.value, 0f)
    }

    @Test
    fun `without a push it never goes past the page`() {
        val spring = Spring()
        spring.start(0f, 1f, 0f)
        repeat(120) {
            spring.step(1f / 60)
            assertTrue(spring.value <= 1f)
        }
    }

    @Test
    fun `it keeps the speed of the finger`() {
        assertTrue(after(0.05f, 3, startSpeed = 5f) > after(0.05f, 3))
    }

    @Test
    fun `the meter reports the average and the slowest frame`() {
        val meter = FrameMeter()
        meter.start()
        var time = 1L
        repeat(11) { meter.frame(time); time += 20_000_000 }
        assertEquals("50 frames a second, slowest 20 ms", meter.result())
    }

    @Test
    fun `a very short movement is not judged`() {
        val meter = FrameMeter()
        meter.start()
        repeat(5) { meter.frame(it + 1L) }
        assertNull(meter.result())
    }
}
