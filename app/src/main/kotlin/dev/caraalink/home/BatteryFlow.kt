package dev.caraalink.home

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import kotlin.math.abs
import kotlin.math.roundToInt

/** How many milliamps go into the phone's battery. Below zero it is losing power, even when a cable is in. */
object BatteryFlow {
    private const val NEVER_MILLIAMPS = 20_000 // no phone charges with 20 A, so a bigger number is in millionths

    /** Null when this phone doesn't tell. */
    fun now(context: Context): Int? {
        val battery = context.getSystemService(BatteryManager::class.java) ?: return null
        val milliamps = milliamps(battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)) ?: return null
        val store = context.getSharedPreferences("battery", Context.MODE_PRIVATE)
        if (!hasCable(context) && abs(milliamps) > 50) {
            // Without a cable every battery loses power. A phone that says more than zero now counts the other way round.
            if (store.getBoolean("reversed", false) != milliamps > 0) store.edit().putBoolean("reversed", milliamps > 0).apply()
            return -abs(milliamps)
        }
        return if (store.getBoolean("reversed", false)) -milliamps else milliamps
    }

    /** Android asks for millionths of an ampere, but some phones give thousandths. */
    internal fun milliamps(given: Int): Int? = when {
        given == Int.MIN_VALUE || given == Int.MAX_VALUE || given == 0 -> null
        abs(given) >= NEVER_MILLIAMPS -> given / 1_000
        else -> given
    }

    private fun hasCable(context: Context) =
        context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0

    fun words(milliamps: Int) = if (milliamps > 0) "+$milliamps mA" else "$milliamps mA"
}

/** The number jumps all the time, so this shows the average of the last few seconds, in steps of ten. */
class SteadyFlow {
    private val last = ArrayDeque<Int>()

    fun add(milliamps: Int?): Int? {
        if (milliamps == null) return null.also { last.clear() }
        last.addLast(milliamps)
        if (last.size > SECONDS) last.removeFirst()
        return (last.average() / 10).roundToInt() * 10
    }

    private companion object {
        const val SECONDS = 6
    }
}
