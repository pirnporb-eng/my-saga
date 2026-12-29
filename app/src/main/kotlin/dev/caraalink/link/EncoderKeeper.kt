package dev.caraalink.link

/**
 * Owns the one video encoder of a session. When a new one can't start, for example because the phone is still
 * freeing the last one, it tries again a few times by itself. After [close] it never makes another.
 */
internal class EncoderKeeper<E : Any>(
    private val stop: (E) -> Unit,
    private val later: (delayMs: Long, again: () -> Unit) -> Unit,
    private val log: (String) -> Unit,
) {
    @Volatile var current: E? = null
        private set
    /** No encoder yet, but another try is coming. */
    @Volatile var isTrying = false
        private set
    private var closed = false
    private var request = 0

    /** Stops the old encoder and starts a new one: the first of [ways] that works. Each must clean up after itself when it fails. */
    @Synchronized
    fun replace(ways: List<() -> E>, ready: (E) -> Unit) {
        if (closed) return
        current?.let(stop)
        current = null
        attempt(++request, 0, ways, ready)
    }

    @Synchronized
    fun close() {
        closed = true
        isTrying = false
        current?.let(stop)
        current = null
    }

    @Synchronized
    private fun attempt(of: Int, failures: Int, ways: List<() -> E>, ready: (E) -> Unit) {
        if (closed || of != request) return // the cable is out, or the car asked for something newer
        val new = ways.firstNotNullOfOrNull { start ->
            runCatching(start).onFailure { log("encoder start failed: $it") }.getOrNull()
        }
        if (new != null) {
            isTrying = false
            current = new
            ready(new)
            return
        }
        val wait = WAITS_MS.getOrNull(failures)
        isTrying = wait != null
        if (wait == null) return log("encoder: giving up until the car asks again")
        log("encoder: trying again in $wait ms")
        later(wait) { attempt(of, failures + 1, ways, ready) }
    }

    companion object {
        internal val WAITS_MS = listOf(500L, 1_000L, 2_000L, 4_000L, 8_000L)
    }
}
