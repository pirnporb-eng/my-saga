package dev.caraalink.aa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingPolicyTest {
    @Test
    fun startsLockedUntilAStandstillIsMeasured() {
        assertTrue(DrivingPolicy(false).restricted)
        val p = DrivingPolicy(true)
        p.lockIfQuiet(60_000)
        assertTrue(p.restricted)
        p.stand(from = 61_000, to = 65_000)
        assertTrue(p.restricted)
        p.stand(from = 66_000, to = 66_000)
        assertFalse(p.restricted)
    }

    @Test
    fun movingLocksAtOnce() {
        val p = DrivingPolicy(true)
        p.stand(from = 0, to = 5_000)
        assertFalse(p.restricted)
        p.onSpeed(2.5f, 6_000)
        assertTrue(p.restricted)
    }

    @Test
    fun unlocksOnlyAfterFiveSecondsStopped() {
        val p = DrivingPolicy(true)
        p.onSpeed(10f, 0)
        p.stand(from = 1_000, to = 5_000)
        p.onSpeed(0f, 5_900)
        assertTrue(p.restricted)
        p.onSpeed(0f, 6_000)
        assertFalse(p.restricted)
    }

    @Test
    fun crawlingRestartsTheWait() {
        val p = DrivingPolicy(true)
        p.onSpeed(10f, 0)
        p.onSpeed(0f, 1_000)
        p.onSpeed(1.5f, 4_000)
        p.onSpeed(0f, 5_000)
        p.onSpeed(0f, 7_000)
        assertTrue(p.restricted)
        p.onSpeed(0f, 10_000)
        assertFalse(p.restricted)
    }

    @Test
    fun losingLocationLocksAndRegainingItNeedsAStandstill() {
        val p = DrivingPolicy(true)
        p.onAccess(false)
        assertTrue(p.restricted)
        p.stand(from = 0, to = 60_000)
        assertTrue(p.restricted)
        p.onAccess(true)
        assertTrue(p.restricted)
        p.stand(from = 61_000, to = 66_000)
        assertFalse(p.restricted)
    }

    @Test
    fun aQuietGpsLocksAParkedCar() {
        val p = DrivingPolicy(true)
        p.stand(from = 0, to = 10_000)
        p.lockIfQuiet(15_000)
        assertFalse(p.restricted)
        p.lockIfQuiet(15_001)
        assertTrue(p.restricted)
    }

    @Test
    fun afterAGapStandingStillIsMeasuredAgain() {
        val p = DrivingPolicy(true)
        p.stand(from = 0, to = 10_000)
        p.onSpeed(0f, 60_000) // no check in between
        assertTrue(p.restricted)
        p.stand(from = 61_000, to = 64_000)
        assertTrue(p.restricted)
        p.onSpeed(0f, 65_000)
        assertFalse(p.restricted)
    }

    @Test
    fun theSettingUnlocksAllButVideo() {
        assertEquals(DrivingPolicy.STATUS_MOVING, DrivingPolicy.status(restricted = true, unlocked = false))
        assertEquals(DrivingPolicy.STATUS_NO_VIDEO, DrivingPolicy.status(restricted = true, unlocked = true))
        assertEquals(DrivingPolicy.STATUS_PARKED, DrivingPolicy.status(restricted = false, unlocked = true))
    }

    /** One fix a second, like a real GPS. */
    private fun DrivingPolicy.stand(from: Long, to: Long) {
        for (now in from..to step 1_000) onSpeed(0f, now)
    }
}
