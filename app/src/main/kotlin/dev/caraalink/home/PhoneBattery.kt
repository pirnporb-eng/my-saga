package dev.caraalink.home

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/** The phone's battery. */
data class PhoneBattery(val percent: Int, val charging: Boolean) {
    override fun toString() = "$percent%" + if (charging) ", charging" else ""

    companion object {
        fun now(context: Context): PhoneBattery? {
            // Android keeps the last battery message, so there is nothing to wait for.
            val news = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
            val level = news.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val full = news.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level < 0 || full <= 0) return null
            val status = news.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            return PhoneBattery(level * 100 / full, charging)
        }
    }
}
