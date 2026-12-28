package dev.caraalink.drive

import dev.caraalink.ui.kilometres
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TripsTest {
    @Test fun `trips and the odometer go on past 1000 km from the number typed in`() {
        val before = Trips(a = 999_950.0, b = 10.0, odometer = 48_215_000.0, lastHeard = 1_000)
        val after = before.plus(100.0, 5_000, 20f, 6_000)
        assertEquals("1,000.0 km", DrivePage.km(after.a))
        assertEquals(110.0, after.b, 0.001)
        assertEquals(48_215_100.0, after.odometer!!, 0.001)
    }

    @Test fun `without a number typed in the odometer stays empty`() = assertNull(Trips().plus(50.0, 1_000, 10f, 1_000).odometer)

    @Test fun `a long break starts a new drive but keeps the trips`() {
        val before = Trips(a = 500.0, drive = 500.0, driveTime = 60_000, topSpeed = 30f, lastHeard = 1_000)
        val after = before.plus(10.0, 1_000, 10f, 1_000 + Trips.NEW_DRIVE_AFTER + 1)
        assertEquals(10.0, after.drive, 0.001)
        assertEquals(10f, after.topSpeed)
        assertEquals(510.0, after.a, 0.001)
        assertEquals(510.0, before.plus(10.0, 1_000, 10f, 1_000 + Trips.NEW_DRIVE_AFTER).drive, 0.001)
    }

    @Test fun `average counts the stops`() = assertEquals(30, Trips(drive = 500.0, driveTime = 60_000).averageKmh)

    @Test fun `distance comes from the speed, standing still adds nothing`() {
        assertEquals(20.0, Trips.metresBetween(19f, 21f, 1_000, 999f), 0.001)
        assertEquals(0.0, Trips.metresBetween(0.5f, 0.4f, 1_000, 8f), 0.001)
    }

    @Test fun `a tunnel is a straight line, a jump is left out`() {
        assertEquals(900.0, Trips.metresBetween(20f, 20f, 40_000, 900f), 0.001)
        assertEquals(0.0, Trips.metresBetween(20f, 20f, 10_000, 9_000f), 0.001)
        assertEquals(0.0, Trips.metresBetween(0f, 0f, 600_000, 40f), 0.001)
    }

    @Test fun `only a real distance can be typed in`() {
        assertEquals(1284.3, kilometres("1284,3")!!, 0.001)
        assertEquals(356.0, kilometres(" 356 ")!!, 0.001)
        for (wrong in listOf("", ".", "-5", "12.34", "1.2.3", "99999999")) assertNull(wrong, kilometres(wrong))
    }

    @Test fun `long drives are shown in hours`() {
        assertEquals("51 min", DrivePage.clock(51 * 60_000L))
        assertEquals("2 h 5 min", DrivePage.clock(125 * 60_000L))
    }
}
