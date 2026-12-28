package dev.caraalink.meter

/** Turns the adapter's text answers into numbers. No Bluetooth in here, so it is easy to test. */
object ObdParser {

    /**
     * Finds the data bytes for [pid] in an answer such as "41 0C 1A F8".
     * 41 means "answer to a mode 01 question" and 0C repeats which question it was.
     * Returns null when the car didn't answer (for example "NO DATA").
     */
    fun dataBytes(answer: String, pid: Int, byteCount: Int): IntArray? =
        dataLines(answer, pid, byteCount).firstOrNull()

    fun value(answer: String, pid: ObdPid): Double? =
        dataBytes(answer, pid.number, pid.byteCount)?.let(pid::decode)

    /**
     * Questions 00, 20 and 40 ask "which PIDs do you support?". The answer is 32 bits,
     * one for each of the next 32 PIDs. Several computers in the car can answer, so join them all.
     */
    fun supportedPids(answer: String, basePid: Int): Set<Int> {
        val found = mutableSetOf<Int>()
        for (bytes in dataLines(answer, basePid, byteCount = 4)) {
            for (bit in 0 until 32) {
                val isSet = bytes[bit / 8] shr (7 - bit % 8) and 1 == 1
                if (isSet) found += basePid + bit + 1
            }
        }
        return found
    }

    /** "ATRV" asks the adapter itself for the battery voltage; it answers like "12.6V". */
    fun adapterVoltage(answer: String): Double? =
        Regex("""(\d{1,2}\.\d+)\s*V""", RegexOption.IGNORE_CASE).find(answer)?.groupValues?.get(1)?.toDoubleOrNull()

    private fun dataLines(answer: String, pid: Int, byteCount: Int): List<IntArray> {
        val start = "41%02X".format(pid)
        return answer.uppercase().split('\r', '\n').mapNotNull { line ->
            val hex = line.filterNot { it.isWhitespace() }
            val from = hex.indexOf(start)
            if (from < 0) return@mapNotNull null
            val data = hex.substring(from + start.length)
            if (data.length < byteCount * 2) return@mapNotNull null
            val bytes = (0 until byteCount).map { data.substring(it * 2, it * 2 + 2).toIntOrNull(16) }
            if (bytes.any { it == null }) null else bytes.filterNotNull().toIntArray()
        }
    }
}
