package dev.caraalink.parked

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ParkedTest {
    @Test fun `an old place is called weak, and a very old one isn't used`() {
        assertFalse(Parked.isWeak(30_000))
        assertTrue(Parked.isWeak(5 * 60_000L) && Parked.isUsable(5 * 60_000L))
        assertFalse(Parked.isUsable(31 * 60_000L))
    }

    @Test fun `a place is written with points, also south and west`() =
        assertEquals("-3.100000,-101.600000", Parked.point(ParkedSpot(-3.1, -101.6, 0, weak = false)))

    @Test fun `places fall on the right piece of the map`() {
        assertEquals(256 * 65536 to 256 * 65536, MapPicture.pixelOf(0.0, 0.0))
        // Kuala Lumpur's piece at zoom 17, worked out with the formula of the OpenStreetMap wiki
        val (x, y) = MapPicture.pixelOf(3.139, 101.6869)
        assertEquals(102559 to 64392, x / 256 to y / 256)
    }

    @Test fun `the pieces cover the whole picture`() {
        assertEquals(0..2, MapPicture.pieces(100, 640))
        assertEquals(0..0, MapPicture.pieces(0, 256))
        assertEquals(0..1, MapPicture.pieces(1, 256))
    }
}
