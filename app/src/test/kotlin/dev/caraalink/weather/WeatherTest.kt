package dev.caraalink.weather

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherTest {
    private fun answer(code: Int, chances: List<Int?>) = """{"current":{"time":1000,"interval":900,"temperature_2m":30.6,"weather_code":$code,"is_day":1},
        "hourly":{"time":${chances.indices.map { it * 3600 }},"precipitation_probability":$chances}}"""

    private fun read(code: Int, vararg chances: Int?) = Weather.read(answer(code, chances.toList())) { "${it / 3600} PM" }

    @Test fun `says when rain is likely, and leaves out the hour that has begun`() {
        assertEquals("Rain around 2 PM", read(2, 90, 20, 60, 80).rain)
        assertEquals(31, read(2, 0).degrees)
        assertEquals("Partly cloudy", read(2, 0).sky)
    }

    @Test fun `a missing chance counts as dry`() = assertEquals("No rain expected soon", read(3, null, null, 49).rain)

    @Test fun `does not foretell rain while it rains`() = assertEquals("Take care on wet roads", read(63, 90, 90).rain)

    @Test fun `every known code has a name`() {
        val codes = listOf(0, 1, 2, 3, 45, 48, 51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 71, 73, 75, 77, 80, 81, 82, 85, 86, 95, 96, 97, 99)
        assertTrue(codes.none { Weather.skyOf(it) == "Weather" })
    }

    @Test fun `only sends the area`() {
        assertTrue("latitude=3.1&longitude=101.7&" in WeatherNow.addressFor(3.13912, 101.68653))
    }
}
