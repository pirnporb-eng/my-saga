package dev.caraalink.video

/**
 * Keeps the picture fresh when the car screen can't take frames as fast as Android Auto draws them.
 *
 * Without it, frames wait in a line and every one the driver sees is a little old, which feels like slow touch.
 * With it, a new frame waits here while the car is busy, and only the newest one is ever kept.
 * Frames are skipped before they are encoded, so the video sent to the car has no gaps.
 *
 * Not thread-safe: use it from one thread.
 */
class NewestFrameGate(
    private val carIsBusy: () -> Boolean,
    private val show: (frame: Int) -> Unit,
    private val skip: (frame: Int) -> Unit,
    private val nowMs: () -> Long,
    /** Something covers the picture. The newest frame is kept, so it is there at once when the cover goes away. */
    private val isCovered: () -> Boolean = { false },
) {
    private var waiting: Int? = null
    private var waitingSince = 0L

    /** A new frame is ready. Returns true when it has to wait, so the caller should [retry] soon. */
    fun onFrame(frame: Int): Boolean {
        val older = waiting
        if (older != null) skip(older) else waitingSince = nowMs()
        waiting = frame
        return retry()
    }

    /** Shows the waiting frame if the car is ready. Returns true when it still has to wait. */
    fun retry(): Boolean {
        val frame = waiting ?: return false
        if (isCovered()) return true
        // Never hold the picture for long: if the car stopped asking, the old recovery code has to see new frames.
        if (carIsBusy() && nowMs() - waitingSince < MAX_WAIT_MS) return true
        waiting = null
        show(frame)
        return false
    }

    companion object {
        const val MAX_WAIT_MS = 100L
    }
}
