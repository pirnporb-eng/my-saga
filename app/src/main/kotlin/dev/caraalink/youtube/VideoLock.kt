package dev.caraalink.youtube

import dev.caraalink.aa.DrivingPolicy

/**
 * Says when a video may be on the car's screen: only while the car is known to stand still, by the same rules as
 * Android Auto's own locks. The setting "Unlock while moving" is not asked here on purpose, because it never counts for video.
 */
class VideoLock {
    enum class State { FREE, STOPPING, MOVING, NO_GPS }

    private val policy = DrivingPolicy(locationAllowed = true)

    /** Call it every second. [kmh] is null when nobody knows the speed, and then it locks at once. */
    fun check(kmh: Int?, nowMs: Long): State {
        if (kmh == null) {
            policy.onAccess(false)
            policy.onAccess(true)
            return State.NO_GPS
        }
        policy.onSpeed(kmh / 3.6f, nowMs)
        return when {
            !policy.restricted -> State.FREE
            kmh / 3.6f <= DrivingPolicy.STOPPED_MPS -> State.STOPPING
            else -> State.MOVING
        }
    }
}
