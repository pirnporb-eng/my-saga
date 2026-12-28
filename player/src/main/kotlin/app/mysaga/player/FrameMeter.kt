package app.mysaga.player

import kotlin.math.roundToInt

/** Measures how smooth one movement was, from the time between its frames. */
class FrameMeter {
    private var last = 0L
    private var total = 0L
    private var slowest = 0L
    private var frames = 0

    fun start() {
        last = 0L
        total = 0L
        slowest = 0L
        frames = 0
    }

    fun frame(nanos: Long) {
        if (last != 0L) {
            val gap = nanos - last
            total += gap
            slowest = maxOf(slowest, gap)
            frames++
        }
        last = nanos
    }

    /** Null when the movement was too short to judge. */
    fun result(): String? {
        if (frames < 10) return null
        val perSecond = (frames * 1_000_000_000.0 / total).roundToInt()
        return "$perSecond frames a second, slowest ${slowest / 1_000_000} ms"
    }
}
