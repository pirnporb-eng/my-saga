package dev.caraalink.parked

import android.content.Context
import java.io.File

/** Where the car was left. [weak] means the GPS had no good signal at the end, so the car is somewhere near. */
data class ParkedSpot(
    val latitude: Double,
    val longitude: Double,
    val time: Long,
    val weak: Boolean,
    val street: String? = null,
    val note: String? = null,
    val hasMap: Boolean = false,
)

/** Keeps one spot on the phone. The next one takes its place. */
object ParkedStore {
    fun prefs(context: Context) = context.getSharedPreferences("parked", Context.MODE_PRIVATE)

    fun picture(context: Context) = File(context.filesDir, "parked.png")

    fun isWanted(context: Context) = prefs(context).getBoolean("wanted", true)
    fun setWanted(context: Context, wanted: Boolean) = prefs(context).edit().putBoolean("wanted", wanted).apply()

    fun spot(context: Context): ParkedSpot? {
        val saved = prefs(context)
        return ParkedSpot(
            // Android's store has no decimals this exact, so they are kept as text.
            latitude = saved.getString("latitude", null)?.toDoubleOrNull() ?: return null,
            longitude = saved.getString("longitude", null)?.toDoubleOrNull() ?: return null,
            time = saved.getLong("time", 0),
            weak = saved.getBoolean("weak", false),
            street = saved.getString("street", null),
            note = saved.getString("note", null),
            hasMap = saved.getBoolean("hasMap", false),
        )
    }

    fun save(context: Context, spot: ParkedSpot) = prefs(context).edit()
        .putString("latitude", spot.latitude.toString()).putString("longitude", spot.longitude.toString())
        .putLong("time", spot.time).putBoolean("weak", spot.weak)
        .putString("street", spot.street).putString("note", spot.note)
        .putBoolean("hasMap", spot.hasMap).apply()

    fun setNote(context: Context, note: String) = prefs(context).edit().putString("note", note.trim().take(60).ifEmpty { null }).apply()

    fun forget(context: Context) {
        picture(context).delete()
        prefs(context).edit().remove("latitude").remove("longitude").remove("street").remove("note").remove("hasMap").apply()
    }
}
