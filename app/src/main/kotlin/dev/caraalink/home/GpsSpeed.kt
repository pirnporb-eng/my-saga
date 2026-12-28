package dev.caraalink.home

import android.os.SystemClock
import kotlin.math.roundToInt

/** The last speed the phone's GPS gave. The driving lock measures it, and the home screen shows it. */
object GpsSpeed {
    private const val FRESH_MS = 5_000L

    @Volatile private var last: Pair<Float, Long>? = null

    fun update(metresPerSecond: Float, now: Long = SystemClock.elapsedRealtime()) {
        last = metresPerSecond to now
    }

    /** In km/h, or null when the GPS has gone quiet. An old speed would be a wrong one. */
    fun kmh(now: Long = SystemClock.elapsedRealtime()): Int? {
        val (speed, at) = last ?: return null
        return if (now - at <= FRESH_MS) (speed * 3.6f).roundToInt() else null
    }
}
