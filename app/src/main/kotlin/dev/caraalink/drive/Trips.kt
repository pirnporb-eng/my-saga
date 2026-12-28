package dev.caraalink.drive

/** Distances in metres and times in milliseconds. Every change makes a new copy, which keeps the counting easy to test. */
data class Trips(
    val a: Double = 0.0,
    val b: Double = 0.0,
    /** The car's own number, typed in by the driver and counted on from there. Null until then. */
    val odometer: Double? = null,
    val drive: Double = 0.0,
    val driveTime: Long = 0,
    /** In metres a second. */
    val topSpeed: Float = 0f,
    /** When the GPS last said something, by the phone's clock. */
    val lastHeard: Long = 0,
) {
    /** Average speed of this drive in km/h, stops included, like a car's own trip computer. */
    val averageKmh: Int get() = if (driveTime < 10_000) 0 else (drive / driveTime * 3_600).toInt()

    /** Adds one step of the road. After a long break it begins a new drive; the other counters go on. */
    fun plus(metres: Double, millis: Long, speed: Float, now: Long): Trips {
        val old = if (now - lastHeard > NEW_DRIVE_AFTER) copy(drive = 0.0, driveTime = 0, topSpeed = 0f) else this
        return old.copy(
            a = a + metres,
            b = b + metres,
            odometer = odometer?.plus(metres),
            drive = old.drive + metres,
            driveTime = old.driveTime + millis,
            topSpeed = maxOf(old.topSpeed, speed),
            lastHeard = now,
        )
    }

    companion object {
        /** A stop for petrol or food still belongs to the same drive. */
        const val NEW_DRIVE_AFTER = 30 * 60_000L

        private const val STANDING_STILL = 0.8f // below 3 km/h it is mostly the GPS that wanders
        private const val LONGEST_STEP = 5_000L
        private const val IMPOSSIBLE_SPEED = 70.0 // 250 km/h

        /**
         * How far the car went between two GPS answers. Normally speed times time, because the position jumps about more.
         * After a gap, such as a tunnel, it is the straight line between the two places instead.
         */
        fun metresBetween(speedBefore: Float, speedNow: Float, millis: Long, straightLine: Float): Double = when {
            millis <= 0 -> 0.0
            millis <= LONGEST_STEP -> {
                val speed = (speedBefore + speedNow) / 2
                if (speed < STANDING_STILL) 0.0 else speed * millis / 1000.0
            }
            straightLine < 100 || straightLine / (millis / 1000.0) > IMPOSSIBLE_SPEED -> 0.0
            else -> straightLine.toDouble()
        }
    }
}
