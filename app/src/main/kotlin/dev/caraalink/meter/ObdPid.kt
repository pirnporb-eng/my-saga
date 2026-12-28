package dev.caraalink.meter

/**
 * The readings the meter knows how to ask the car for.
 *
 * Every petrol car since OBD-II answers "mode 01" questions. Each question has a number (the PID),
 * and the formula that turns the answer's bytes into a real value is fixed by the SAE J1979 standard.
 */
enum class ObdPid(val number: Int, val byteCount: Int, private val formula: (IntArray) -> Double) {
    ENGINE_LOAD(0x04, 1, { it[0] * 100.0 / 255 }),
    COOLANT_TEMP(0x05, 1, { it[0] - 40.0 }),
    RPM(0x0C, 2, { (it[0] * 256 + it[1]) / 4.0 }),
    SPEED(0x0D, 1, { it[0].toDouble() }),
    INTAKE_TEMP(0x0F, 1, { it[0] - 40.0 }),
    THROTTLE(0x11, 1, { it[0] * 100.0 / 255 }),
    FUEL_LEVEL(0x2F, 1, { it[0] * 100.0 / 255 }),
    VOLTAGE(0x42, 2, { (it[0] * 256 + it[1]) / 1000.0 }),
    ;

    /** What we send to the adapter, for example "010C" for engine speed. */
    val command: String = "01%02X".format(number)

    fun decode(bytes: IntArray): Double = formula(bytes)
}
