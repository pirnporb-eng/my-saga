package dev.caraalink.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeGridTest {
    private val start = HomeLook.MAP.start

    private fun check(page: List<Spot>) {
        for (spot in page) {
            assertTrue(spot.col + spot.size.wide <= 4 && spot.row + spot.size.high <= 4)
            assertTrue(spot.size in spot.widget.sizes)
        }
        assertEquals("overlap", page.sumOf { it.size.wide * it.size.high }, Integer.bitCount(page.fold(0) { all, spot -> all or spot.cells }))
    }

    @Test fun `the pages to start from are full and can be saved`() = HomeLook.entries.forEach {
        check(it.start)
        assertEquals(16, it.start.sumOf { spot -> spot.size.wide * spot.size.high })
        assertEquals(it.start, HomeGrid.read(HomeGrid.write(it.start)))
    }

    @Test fun `the map goes to the driver's side and the others make room`() {
        val moves = HomeGrid.moves(start, Widget.MAP)
        assertEquals(setOf(0 to 0, 1 to 0, 0 to 1, 1 to 1), moves.keys)
        moves.values.forEach { check(it); assertEquals(5, it.size) }
        // The clock and the speed only change sides, and the music follows the map.
        val right = moves.getValue(1 to 0).associateBy { it.widget }
        assertEquals(0, right.getValue(Widget.CLOCK).col)
        assertEquals(0, right.getValue(Widget.SPEED).col)
    }

    @Test fun `no move makes widgets overlap or disappear`() = HomeLook.entries.forEach { look ->
        for (widget in look.start.map(Spot::widget)) HomeGrid.moves(look.start, widget).forEach { (cell, page) ->
            check(page)
            assertEquals(look.start.map(Spot::widget).toSet(), page.map(Spot::widget).toSet())
            page.first { it.widget == widget }.let { assertEquals(cell, it.col to it.row) }
        }
    }

    @Test fun `a full page has no room until the map gets smaller`() {
        assertNull(HomeGrid.add(start, Widget.RADIO))
        assertNull(HomeGrid.resizes(start, Widget.CLOCK)[Size(2, 1)])
        val small = HomeGrid.resizes(start, Widget.MAP).getValue(Size(2, 2))
        check(small)
        val radio = HomeGrid.add(small, Widget.RADIO)!!
        check(radio)
        check(HomeGrid.add(radio, Widget.TRIPS)!!)
    }

    @Test fun `a broken saved page is not used`() {
        assertNull(HomeGrid.read(null))
        assertEquals(emptyList<Spot>(), HomeGrid.read(""))
        for (bad in listOf("x", "MAP,0,0,1x1", "CLOCK,4,0,1x1", "CLOCK,0,0,1x1;SPEED,0,0,1x1", "CLOCK,0,0,1x1;CLOCK,1,0,1x1", "CLOCK,a,0,1x1", "CLOCK")) assertNull(bad, HomeGrid.read(bad))
    }

    @Test fun `eight small widgets still move quickly`() {
        val page = Widget.entries.fold(emptyList<Spot>()) { page, widget -> HomeGrid.add(page, widget)!! }
        check(page)
        val began = System.nanoTime()
        page.forEach { HomeGrid.moves(page, it.widget).values.forEach(::check) }
        assertTrue((System.nanoTime() - began) / 1e6 < 3000)
    }
}
