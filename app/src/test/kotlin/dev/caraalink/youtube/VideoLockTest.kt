package dev.caraalink.youtube

import dev.caraalink.youtube.VideoLock.State.FREE
import dev.caraalink.youtube.VideoLock.State.MOVING
import dev.caraalink.youtube.VideoLock.State.NO_GPS
import dev.caraalink.youtube.VideoLock.State.STOPPING
import org.junit.Assert.assertEquals
import org.junit.Test

class VideoLockTest {
    private val lock = VideoLock()
    private var now = 0L

    private fun each(seconds: Int, kmh: Int?): VideoLock.State {
        var last = lock.check(kmh, now)
        repeat(seconds) {
            now += 1_000
            last = lock.check(kmh, now)
        }
        return last
    }

    @Test fun `opens only after five seconds of standing still`() {
        assertEquals(STOPPING, each(4, 0))
        assertEquals(FREE, each(1, 0))
    }

    @Test fun `driving off locks at once`() {
        each(6, 0)
        assertEquals(MOVING, lock.check(20, now + 1_000))
    }

    @Test fun `an unknown speed locks at once, and standing still counts from the start again`() {
        each(6, 0)
        assertEquals(NO_GPS, each(1, null))
        assertEquals(STOPPING, each(4, 0))
        assertEquals(FREE, each(1, 0))
    }

    @Test fun `crawling in traffic never opens it`() {
        assertEquals(MOVING, each(60, 5))
    }

    @Test fun `it is locked again after a pause without checks`() {
        each(6, 0)
        assertEquals(STOPPING, lock.check(0, now + 60_000))
    }
}
