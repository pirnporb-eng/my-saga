package dev.caraalink.meter

/** Where the numbers come from, or why there are none. */
enum class MeterStatus { OFF, DEMO, CONNECTING, LIVE, NO_ADAPTER, ADAPTER_NOT_FOUND, CAR_SILENT }

/** Everything the meter shows. A value is null when this car doesn't offer it. */
data class MeterData(
    val status: MeterStatus = MeterStatus.OFF,
    val values: Map<ObdPid, Double> = emptyMap(),
) {
    operator fun get(pid: ObdPid): Double? = values[pid]
}

/** Made-up driving, so the screen can be tried without an OBD adapter. It repeats every 40 seconds. */
object DemoDrive {
    private const val LOOP_SECONDS = 40.0

    fun at(seconds: Double): MeterData {
        val t = seconds % LOOP_SECONDS
        val speed = when {
            t < 4 -> 0.0
            t < 20 -> (t - 4) / 16 * 90
            t < 30 -> 90.0
            else -> 90 * (LOOP_SECONDS - t) / 10
        }
        // Engine speed climbs inside each gear, then drops when the gearbox shifts up.
        val gearTop = listOf(25.0, 50.0, 75.0, 130.0)
        val gear = gearTop.indexOfFirst { speed <= it }
        val gearBottom = if (gear == 0) 0.0 else gearTop[gear - 1]
        val inGear = (speed - gearBottom) / (gearTop[gear] - gearBottom)
        val rpm = if (speed == 0.0) 780.0 else 1400 + inGear * 2000
        val accelerating = t in 4.0..20.0
        return MeterData(
            MeterStatus.DEMO,
            mapOf(
                ObdPid.SPEED to speed,
                ObdPid.RPM to rpm,
                ObdPid.COOLANT_TEMP to 88.0,
                ObdPid.VOLTAGE to 14.1,
                ObdPid.FUEL_LEVEL to 62.0,
                ObdPid.INTAKE_TEMP to 41.0,
                ObdPid.THROTTLE to if (accelerating) 38.0 else 14.0,
                ObdPid.ENGINE_LOAD to if (accelerating) 64.0 else 25.0,
            ),
        )
    }
}
