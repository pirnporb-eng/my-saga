package dev.caraalink.drive

import android.content.Context
import android.location.Location

/** Counts the trips from the GPS and keeps them on the phone. Used from the main thread only. */
object TripMeter {
    private const val SAVE_EVERY = 5_000L
    private const val WORST_ACCURACY = 50f // metres

    private var loaded: Trips? = null
    private var before: Location? = null
    private var savedAt = 0L
    private var paused = false

    fun trips(context: Context): Trips = loaded ?: load(context).also { loaded = it }

    fun heard(context: Context, now: Location) {
        if (!now.hasSpeed() || !now.hasAccuracy() || now.accuracy > WORST_ACCURACY) return
        val last = before
        before = now
        if (last == null) return
        val millis = (now.elapsedRealtimeNanos - last.elapsedRealtimeNanos) / 1_000_000
        val clock = System.currentTimeMillis()
        // After a long break the car may have been driven without the phone, so that way is not guessed.
        val metres = if (millis > Trips.NEW_DRIVE_AFTER) 0.0 else Trips.metresBetween(last.speed, now.speed, millis, last.distanceTo(now))
        val time = if (millis > Trips.NEW_DRIVE_AFTER) 0 else millis
        loaded = trips(context).plus(metres, time, now.speed, clock)
        if (clock - savedAt > SAVE_EVERY) save(context)
    }

    fun resetA(context: Context) = change(context) { it.copy(a = 0.0) }
    fun resetB(context: Context) = change(context) { it.copy(b = 0.0) }

    /** The cable was pulled out, so write down the last metres. */
    fun stop(context: Context) {
        before = null
        save(context)
    }

    fun change(context: Context, how: (Trips) -> Trips) {
        loaded = how(trips(context))
        save(context)
    }

    /** A test with a computer counts too, but nothing of it is kept. */
    fun pause(context: Context, test: Boolean) {
        if (test == paused) return
        if (test) save(context)
        paused = test
        before = null
        loaded = null
    }

    private fun store(context: Context) = context.getSharedPreferences("trips", Context.MODE_PRIVATE)

    // Android's store has no decimals this exact, so the metres are kept as text.
    private fun load(context: Context): Trips {
        val saved = store(context)
        fun metres(name: String) = saved.getString(name, null)?.toDoubleOrNull()
        return Trips(
            a = metres("a") ?: 0.0,
            b = metres("b") ?: 0.0,
            odometer = metres("odometer"),
            drive = metres("drive") ?: 0.0,
            driveTime = saved.getLong("driveTime", 0),
            topSpeed = saved.getFloat("topSpeed", 0f),
            lastHeard = saved.getLong("lastHeard", 0),
        )
    }

    private fun save(context: Context) {
        if (paused) return
        val now = trips(context)
        savedAt = System.currentTimeMillis()
        store(context).edit()
            .putString("a", now.a.toString()).putString("b", now.b.toString())
            .putString("odometer", now.odometer?.toString())
            .putString("drive", now.drive.toString()).putLong("driveTime", now.driveTime)
            .putFloat("topSpeed", now.topSpeed).putLong("lastHeard", now.lastHeard)
            .apply()
    }
}
