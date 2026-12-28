package dev.caraalink.radio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RadioTest {
    @Test fun `next after the last station is the first, and the other way round`() {
        assertEquals("Suria", Radio.stationAfter(STATIONS.last(), 1).name)
        assertEquals("Lite", Radio.stationAfter(STATIONS.first(), -1).name)
        assertEquals("Suria", Radio.stationAfter(null, 1).name)
    }

    @Test fun `every address is tried at once, then it waits longer, but never more than half a minute`() {
        assertEquals(listOf(0L, 2_000L, 4_000L, 6_000L), (1..4).map { Radio.waitAfter(it, addresses = 2) })
        assertEquals(30_000L, Radio.waitAfter(500, addresses = 1))
    }

    @Test fun `nine different stations, all over a safe connection`() {
        assertEquals(9, STATIONS.map { it.name }.toSet().size)
        assertTrue(STATIONS.all { it.logo.startsWith("https://") && it.addresses.isNotEmpty() && it.addresses.all { a -> a.startsWith("https://") } })
    }
}
