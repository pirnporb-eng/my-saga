package dev.caraalink.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.caraalink.computer.PretendDrive
import dev.caraalink.drive.TripMeter
import kotlin.math.roundToInt

/** Reads the phone's GPS for the speedometer and the trips, whether or not Android Auto is running. */
class GpsSpeed(private val context: Context) {
    private val locations = context.getSystemService(LocationManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var listening = false

    // Android 10 still calls the older methods, and a lambda would leave them out.
    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (location.hasAccuracy() && location.accuracy <= GOOD_METRES) lastPlace = location
            if (PretendDrive.speed != null) return
            if (location.hasSpeed()) update(location.speed)
            TripMeter.heard(context, location)
        }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    /** The permission or the GPS switch may come later, so keep trying until it works. */
    private val listen = object : Runnable {
        override fun run() {
            if (!listening) listening = tryToListen()
            if (!listening) main.postDelayed(this, RETRY_MS)
        }
    }

    /** In a test the speed comes from the computer, once a second like a real GPS. */
    private val pretend = object : Runnable {
        override fun run() {
            val speed = PretendDrive.speed ?: return
            update(speed)
            TripMeter.heard(context, Location("test").apply {
                this.speed = speed
                accuracy = 5f
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            })
            main.postDelayed(this, 1_000)
        }
    }

    fun start() {
        main.removeCallbacks(listen)
        main.removeCallbacks(pretend)
        main.post(listen)
        main.post(pretend)
    }

    fun stop() {
        main.removeCallbacks(listen)
        main.removeCallbacks(pretend)
        main.post {
            if (listening) {
                locations.removeUpdates(listener)
                TripMeter.stop(context)
            }
            listening = false
        }
    }

    private fun tryToListen(): Boolean {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper())
            true
        } catch (error: RuntimeException) { // no GPS on this phone, or the permission was just taken away
            false
        }
    }

    companion object {
        private const val RETRY_MS = 3_000L
        private const val FRESH_MS = 5_000L
        private const val GOOD_METRES = 60f

        /** The last good place, kept after the drive to find the car again. */
        var lastPlace: Location? = null
            private set

        @Volatile private var last: Pair<Float, Long>? = null

        internal fun update(metresPerSecond: Float, now: Long = SystemClock.elapsedRealtime()) {
            last = metresPerSecond to now
        }

        /** In km/h, or null when the GPS has gone quiet. An old speed would be a wrong one. */
        fun kmh(now: Long = SystemClock.elapsedRealtime()): Int? {
            val (speed, at) = last ?: return null
            return if (now - at <= FRESH_MS) (speed * 3.6f).roundToInt() else null
        }
    }
}
