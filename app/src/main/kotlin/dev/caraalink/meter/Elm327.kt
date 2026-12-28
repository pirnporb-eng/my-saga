package dev.caraalink.meter

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Talks to an ELM327 OBD adapter. It is a simple conversation: send one line of text,
 * then read until the adapter prints ">" to say it is ready for the next question.
 */
class Elm327(private val input: InputStream, private val output: OutputStream) {

    /** Asks one question and waits for its answer. Throws if the adapter goes quiet. */
    fun ask(command: String, timeoutMs: Long = 2_000): String {
        while (input.available() > 0) input.read() // Drop anything left over from the last question.
        output.write("$command\r".toByteArray(Charsets.US_ASCII))
        output.flush()

        val answer = StringBuilder()
        val giveUpAt = System.nanoTime() + timeoutMs * 1_000_000
        while (true) {
            if (input.available() > 0) {
                val next = input.read()
                if (next < 0) throw IOException("adapter disconnected")
                if (next.toChar() == '>') return answer.toString()
                if (next != 0) answer.append(next.toChar())
            } else {
                if (System.nanoTime() > giveUpAt) throw IOException("adapter did not answer $command")
                Thread.sleep(5)
            }
        }
    }

    /** Resets the adapter, then lets it work out by itself how this car talks. */
    fun setUp() {
        ask("ATZ", timeoutMs = 5_000) // Reset
        ask("ATE0") // Don't repeat my question back
        ask("ATL0") // No extra line breaks
        ask("ATH0") // No message headers
        ask("ATSP0") // Find the car's protocol automatically
    }

    /** Which readings this car offers. Empty when the car isn't answering. */
    fun supportedPids(): Set<Int> {
        // The first question also searches for the protocol, which can take several seconds.
        val all = ObdParser.supportedPids(ask("0100", timeoutMs = 15_000), 0x00).toMutableSet()
        if (0x20 in all) all += ObdParser.supportedPids(ask("0120"), 0x20)
        if (0x40 in all) all += ObdParser.supportedPids(ask("0140"), 0x40)
        return all
    }
}
