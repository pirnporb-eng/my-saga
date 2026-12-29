package dev.caraalink.computer

import android.content.Context
import dev.caraalink.drive.TripMeter

/** The speed that the car simulator on the computer asks for, used instead of the GPS during a test. */
object PretendDrive {
    /** In metres a second, or null when there is no test. */
    @Volatile var speed: Float? = null
        private set

    fun start(context: Context) {
        TripMeter.pause(context, true)
        speed = 0f
    }

    fun setKmh(kmh: Int) {
        if (speed != null) speed = kmh.coerceIn(0, 180) / 3.6f
    }

    /** The real trips and odometer come back as they were before the test. */
    fun stop(context: Context) {
        if (speed == null) return
        speed = null
        TripMeter.pause(context, false)
    }
}
