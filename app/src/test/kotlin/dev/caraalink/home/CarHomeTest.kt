package dev.caraalink.home

import dev.caraalink.video.CarDisplay
import dev.caraalink.video.CarDisplay.Mode
import dev.caraalink.video.CarScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarHomeTest {

    @Test
    fun `speed is shown in kilometres an hour`() {
        GpsSpeed.update(metresPerSecond = 25f, now = 1_000)
        assertEquals(90, GpsSpeed.kmh(now = 2_000))
    }

    @Test
    fun `an old speed is not shown`() {
        GpsSpeed.update(metresPerSecond = 25f, now = 1_000)
        assertNull(GpsSpeed.kmh(now = 7_000))
    }

    @Test
    fun `widgets can be moved only at a known low speed`() {
        assertTrue(CarHomePage.isStanding(0))
        assertTrue(CarHomePage.isStanding(3))
        assertFalse(CarHomePage.isStanding(4))
        assertFalse(CarHomePage.isStanding(null))
    }

    @Test
    fun `the player that plays wins over one that is paused`() {
        val paused = Song("Old", "", "one", playing = false)
        val playing = Song("New", "", "two", playing = true)
        assertEquals(playing, PhoneMusic.pickSong(listOf(paused, playing)))
        assertEquals(paused, PhoneMusic.pickSong(listOf(paused)))
        assertNull(PhoneMusic.pickSong(emptyList()))
    }

    @Test
    fun `the widget says what Android Auto needs`() {
        assertEquals("Needs a tap on your phone", CarDisplay.autoState(Mode.STATUS, CarScreen.WAITING))
        assertEquals("Tap to start", CarDisplay.autoState(Mode.STATUS, CarScreen.CLOSED))
        // The last message is remembered while Android Auto is on, and must not be shown then.
        assertEquals("Tap to open", CarDisplay.autoState(Mode.AA, CarScreen.WAITING))
    }
}
