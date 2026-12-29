package dev.caraalink.parked

import android.content.Context
import android.content.Intent
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.SystemClock
import android.text.format.DateUtils
import dev.caraalink.R
import dev.caraalink.home.GpsSpeed
import java.util.Locale
import java.util.concurrent.Executors

/** Saves the spot after a drive, and helps to find it again. */
object Parked {
    private const val MAPS = "com.google.android.apps.maps"
    private const val TOO_OLD_MS = 30 * 60_000L // then the car has been driven on without GPS
    private const val FRESH_MS = 2 * 60_000L

    private val worker = Executors.newSingleThreadExecutor()

    /** The cable is out. The place is the last one the GPS gave during the drive, so nothing is measured now. */
    fun driveEnded(context: Context, place: Location? = GpsSpeed.lastPlace) {
        if (!ParkedStore.isWanted(context)) return
        ParkedStore.forget(context)
        if (place == null) return
        val spot = spotOf(place, SystemClock.elapsedRealtime(), System.currentTimeMillis()) ?: return
        ParkedStore.save(context, spot)
        ParkedNotice.show(context, spot)
        lookUp(context)
    }

    fun driveStarted(context: Context) = ParkedNotice.hide(context)

    private fun spotOf(place: Location, now: Long, clock: Long): ParkedSpot? {
        val age = now - place.elapsedRealtimeNanos / 1_000_000
        return if (isUsable(age)) ParkedSpot(place.latitude, place.longitude, clock, weak = isWeak(age)) else null
    }

    internal fun isUsable(age: Long) = age < TOO_OLD_MS
    internal fun isWeak(age: Long) = age > FRESH_MS

    /** Asks for the street name and the map picture, when they are not there yet. Both need internet. */
    fun lookUp(context: Context) {
        val app = context.applicationContext
        worker.execute {
            val spot = ParkedStore.spot(app) ?: return@execute
            val file = ParkedStore.picture(app)
            if (spot.street != null && spot.hasMap) return@execute
            val street = spot.street ?: runCatching { streetOf(app, spot) }.getOrNull()
            val hasMap = spot.hasMap || runCatching { MapPicture.save(app, spot, file) }.isSuccess
            val now = ParkedStore.spot(app)
            if (now?.time != spot.time) return@execute // the car has been parked somewhere else since
            if (street == spot.street && hasMap == spot.hasMap) return@execute
            val full = now.copy(street = street, hasMap = hasMap)
            ParkedStore.save(app, full)
            ParkedNotice.update(app, full)
        }
    }

    @Suppress("DEPRECATION") // the newer way needs Android 13
    private fun streetOf(context: Context, spot: ParkedSpot): String? {
        if (!Geocoder.isPresent()) return null
        val found = Geocoder(context, Locale.getDefault()).getFromLocation(spot.latitude, spot.longitude, 1)?.firstOrNull() ?: return null
        return listOfNotNull(found.thoroughfare, found.subThoroughfare).joinToString(" ").ifEmpty { found.subLocality ?: found.locality }
    }

    fun hour(context: Context, spot: ParkedSpot): String = DateUtils.formatDateTime(context, spot.time, DateUtils.FORMAT_SHOW_TIME)

    fun whenParked(context: Context, spot: ParkedSpot): String {
        return if (DateUtils.isToday(spot.time)) context.getString(R.string.parked_today, hour(context, spot))
        else DateUtils.formatDateTime(context, spot.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)
    }

    fun place(context: Context, spot: ParkedSpot): String? {
        val weak = if (spot.weak) context.getString(R.string.parked_weak) else null
        return listOfNotNull(spot.street, weak).joinToString(". ").ifEmpty { null }
    }

    /** Walking directions in Google Maps, or the spot in any other map app. */
    fun walkIntent(context: Context, spot: ParkedSpot): Intent {
        val google = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${point(spot)}&mode=w")).setPackage(MAPS)
        val other = Intent(Intent.ACTION_VIEW, Uri.parse("geo:${point(spot)}?q=${point(spot)}"))
        return (if (google.resolveActivity(context.packageManager) != null) google else other).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun shareIntent(context: Context, spot: ParkedSpot): Intent {
        val words = listOfNotNull(context.getString(R.string.parked_share, "https://maps.google.com/?q=${point(spot)}"), spot.note).joinToString("\n")
        return Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words), null)
    }

    internal fun point(spot: ParkedSpot) = String.format(Locale.ROOT, "%.6f,%.6f", spot.latitude, spot.longitude)
}
