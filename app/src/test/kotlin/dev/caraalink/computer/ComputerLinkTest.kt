package dev.caraalink.computer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class ComputerLinkTest {
    @Test fun `understands what the simulator says`() {
        assertEquals(Order.Code("0042"), Order.read("CODE 0042\r"))
        assertEquals(Order.Speed(60), Order.read("SPEED 60"))
        assertEquals(Order.Unplug, Order.read("UNPLUG"))
        assertNull(Order.read("SPEED fast"))
        assertNull(Order.read("STILL HERE"))
        assertNull(Order.read(""))
    }

    @Test fun `only lets the home network in`() {
        for (near in listOf("192.168.1.5", "10.0.0.8", "172.20.10.2", "127.0.0.1")) assertTrue(near, ComputerLink.isNearby(InetAddress.getByName(near)))
        assertFalse(ComputerLink.isNearby(InetAddress.getByName("8.8.8.8")))
    }
}
