package dev.caraalink.meter

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A pretend adapter: it answers each command from [answers], like a real ELM327 would. */
private class FakeAdapter(private val answers: Map<String, String>) {
    private val waiting = ArrayDeque<Int>()
    val asked = mutableListOf<String>()

    val input = object : InputStream() {
        override fun available() = waiting.size
        override fun read() = waiting.removeFirstOrNull() ?: -1
    }
    val output = object : ByteArrayOutputStream() {
        override fun flush() {
            val command = toString().trim()
            reset()
            asked += command
            answers[command]?.let { text -> "$text\r\r>".forEach { waiting.addLast(it.code) } }
        }
    }
}

class Elm327Test {
    private val setup = listOf("ATZ", "ATE0", "ATL0", "ATH0", "ATSP0").associateWith { "OK" }

    @Test fun `sets up, then asks for every list the car says it has`() {
        val adapter = FakeAdapter(setup + mapOf(
            "0100" to "SEARCHING...\r4100BE3EB811",
            "0120" to "412080020001",
            "0140" to "414040000000",
        ))
        val elm = Elm327(adapter.input, adapter.output)
        elm.setUp()
        val pids = elm.supportedPids()
        assertTrue(pids.containsAll(listOf(0x0C, 0x0D, 0x2F, 0x42)))
        assertEquals(setup.keys.toList() + listOf("0100", "0120", "0140"), adapter.asked)
    }

    @Test fun `a car with the ignition off offers nothing`() {
        val adapter = FakeAdapter(mapOf("0100" to "SEARCHING...\rUNABLE TO CONNECT"))
        assertTrue(Elm327(adapter.input, adapter.output).supportedPids().isEmpty())
    }

    @Test fun `a quiet adapter is an error, not a wait forever`() {
        val adapter = FakeAdapter(emptyMap())
        assertThrows(IOException::class.java) { Elm327(adapter.input, adapter.output).ask("010C", timeoutMs = 50) }
    }

    @Test fun `demo numbers stay in range for the whole loop`() {
        for (tenth in 0..800) {
            val data = DemoDrive.at(tenth / 10.0)
            assertTrue(data[ObdPid.SPEED]!! in 0.0..90.0)
            assertTrue(data[ObdPid.RPM]!! in 700.0..3500.0)
        }
    }
}
