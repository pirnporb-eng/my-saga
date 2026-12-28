package app.mysaga.player

import kotlin.math.abs
import kotlin.math.exp

/**
 * Moves a value to [target] the way a good spring does: fast at first, soft at the end, no bounce.
 * It works from the real time passed, so a slow frame makes the motion coarser but never slower.
 */
class Spring(private val stiffness: Float = 16f) {
    var value = 0f
        private set
    var speed = 0f // per second
        private set
    var target = 0f
        private set

    fun start(from: Float, to: Float, startSpeed: Float) {
        value = from
        target = to
        speed = startSpeed
    }

    /** Moves on by [seconds]. Returns true once it has arrived. */
    fun step(seconds: Float): Boolean {
        val distance = value - target
        val pull = speed + stiffness * distance
        val fade = exp(-stiffness * seconds)
        value = target + (distance + pull * seconds) * fade
        speed = (speed - stiffness * pull * seconds) * fade

        val arrived = abs(value - target) < 0.0005f && abs(speed) < 0.01f
        if (arrived) {
            value = target
            speed = 0f
        }
        return arrived
    }
}
