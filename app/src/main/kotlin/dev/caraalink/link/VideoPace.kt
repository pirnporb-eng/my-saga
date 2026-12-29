package dev.caraalink.link

/**
 * Keeps a YouTube video moving when the car takes pictures more slowly than the phone makes them.
 *
 * Throwing away a picture that is already encoded freezes the car's screen until the next full one. So the encoder
 * skips pictures before it encodes them, which the eye hardly sees, and makes them smaller when that happens often.
 * Android Auto has its own way: [dev.caraalink.video.NewestFrameGate].
 *
 * Not thread-safe: the caller holds one lock.
 */
class VideoPace(private val normalRate: Int) {
    /** The encoder should skip new pictures now. */
    var isSkipping = false
        private set
    /** What the encoder should use now, in bits per second. */
    var bitRate = normalRate
        private set

    private var isVideo = false
    private var checkedAt = 0L
    private var skips = 0

    /** Call it when a picture was added to the line or taken from it. */
    fun update(waiting: Int, isVideo: Boolean, nowMs: Long) {
        if (isVideo != this.isVideo) {
            this.isVideo = isVideo
            bitRate = if (isVideo) minOf(normalRate, VIDEO_RATE) else normalRate
            checkedAt = nowMs
            skips = 0
        }
        if (!isVideo) {
            isSkipping = false
            return
        }
        if (!isSkipping && waiting >= FULL) {
            isSkipping = true
            skips++
        } else if (isSkipping && waiting <= NEARLY_EMPTY) {
            isSkipping = false
        }
        if (nowMs - checkedAt < CHECK_MS) return
        if (skips >= OFTEN) bitRate = maxOf(bitRate * 3 / 4, minOf(normalRate, LEAST_RATE))
        else if (skips == 0) bitRate = minOf(bitRate * 9 / 8, normalRate, VIDEO_RATE)
        checkedAt = nowMs
        skips = 0
    }

    private companion object {
        /** A real log of 2026-12-30: at about 10 million the simulator nearly kept up, at 30 million it took half. */
        const val VIDEO_RATE = 8_000_000
        const val LEAST_RATE = 3_000_000
        const val FULL = 6
        const val NEARLY_EMPTY = 1
        const val OFTEN = 3
        const val CHECK_MS = 2_000L
    }
}
