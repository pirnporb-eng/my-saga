package dev.caraalink.meter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObdParserTest {
    @Test fun `reads engine speed with and without spaces`() {
        assertEquals(1726.0, ObdParser.value("41 0C 1A F8 \r\r", ObdPid.RPM)!!, 0.0)
        assertEquals(1726.0, ObdParser.value("410C1AF8\r", ObdPid.RPM)!!, 0.0)
    }

    @Test fun `reads speed and temperature`() {
        assertEquals(88.0, ObdParser.value("41 0D 58", ObdPid.SPEED)!!, 0.0)
        assertEquals(-40.0, ObdParser.value("410500", ObdPid.COOLANT_TEMP)!!, 0.0)
        assertEquals(14.1, ObdParser.value("41423714", ObdPid.VOLTAGE)!!, 0.001)
    }

    @Test fun `skips the searching line and uses the first computer that answers`() {
        assertEquals(60.0, ObdParser.value("SEARCHING...\r410D3C\r410D3D\r", ObdPid.SPEED)!!, 0.0)
    }

    @Test fun `no answer, a cut-off answer or another reading's answer gives nothing`() {
        assertNull(ObdParser.value("NO DATA\r", ObdPid.SPEED))
        assertNull(ObdParser.value("410C1A", ObdPid.RPM))
        assertNull(ObdParser.value("410C1AF8", ObdPid.SPEED))
    }

    @Test fun `joins the supported lists of two computers`() {
        val pids = ObdParser.supportedPids("4100BE3EB811\r410080000001\r", 0x00)
        assertTrue(pids.containsAll(listOf(0x01, 0x04, 0x05, 0x0C, 0x0D, 0x20)))
        assertTrue(0x02 !in pids)
    }

    @Test fun `reads the adapter's own voltage`() {
        assertEquals(12.6, ObdParser.adapterVoltage("12.6V\r")!!, 0.0)
        assertNull(ObdParser.adapterVoltage("?\r"))
    }
}
