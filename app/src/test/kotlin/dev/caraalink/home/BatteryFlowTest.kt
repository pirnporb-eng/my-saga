package dev.caraalink.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryFlowTest {
    @Test fun `understands both units`() {
        assertEquals(450, BatteryFlow.milliamps(450_000))
        assertEquals(-320, BatteryFlow.milliamps(-320_000))
        assertEquals(-320, BatteryFlow.milliamps(-320))
        assertNull(BatteryFlow.milliamps(Int.MIN_VALUE))
        assertNull(BatteryFlow.milliamps(0))
    }

    @Test fun `shows the average in steps of ten`() {
        val steady = SteadyFlow()
        assertEquals(400, steady.add(400))
        assertEquals(450, steady.add(504))
        assertNull(steady.add(null))
        assertEquals(-20, steady.add(-23))
    }

    @Test fun `gaining has a plus`() {
        assertEquals("+450 mA", BatteryFlow.words(450))
        assertEquals("-320 mA", BatteryFlow.words(-320))
    }
}
