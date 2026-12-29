package dev.caraalink.aa

/**
 * Decides when Android Auto must be told the car is moving, from GPS speed alone: these head units never report the gear.
 * Moving locks at once; unlocking waits for [STOPPED_MS] of standstill, so a crawl in traffic doesn't flicker.
 * It starts locked, and locks again when the GPS goes quiet or location access is gone, because "unknown" must not mean "parked".
 */
class DrivingPolicy(private var locationAllowed: Boolean) {

    var restricted: Boolean = true
        private set
    private var stoppedSince: Long? = null
    private var heardAt: Long? = null

    /** Gaining access doesn't unlock by itself; only a measured standstill does. */
    fun onAccess(allowed: Boolean) {
        locationAllowed = allowed
        if (!allowed) {
            restricted = true
            stoppedSince = null
        }
    }

    fun onSpeed(metersPerSecond: Float, nowMs: Long) {
        if (!locationAllowed) return
        lockIfQuiet(nowMs) // the car may have moved during a gap, so standing still is measured from here
        heardAt = nowMs
        if (metersPerSecond >= MOVING_MPS) {
            restricted = true
            stoppedSince = null
            return
        }
        if (metersPerSecond > STOPPED_MPS) {
            stoppedSince = null
            return
        }
        val since = stoppedSince ?: nowMs.also { stoppedSince = it }
        if (nowMs - since >= STOPPED_MS) restricted = false
    }

    /** Call this regularly: without news from the GPS nobody knows if the car still stands. */
    fun lockIfQuiet(nowMs: Long) {
        val heard = heardAt
        if (heard != null && nowMs - heard <= QUIET_MS) return
        restricted = true
        stoppedSince = null
    }

    companion object {
        const val MOVING_MPS = 2.0f // about 7 km/h
        const val STOPPED_MPS = 0.8f
        const val STOPPED_MS = 5_000L
        const val QUIET_MS = 5_000L // the speedometer also calls a speed old after this

        /** DrivingStatus flags: 1 no video, 2 no keyboard, 8 no setup, 16 short messages. Voice (4) stays allowed. */
        const val STATUS_PARKED = 0
        const val STATUS_NO_VIDEO = 1
        const val STATUS_MOVING = STATUS_NO_VIDEO or 2 or 8 or 16

        /** What Android Auto is told. The driver's setting [unlocked] never lifts the limit for video. */
        fun status(restricted: Boolean, unlocked: Boolean) = when {
            !restricted -> STATUS_PARKED
            unlocked -> STATUS_NO_VIDEO
            else -> STATUS_MOVING
        }
    }
}
