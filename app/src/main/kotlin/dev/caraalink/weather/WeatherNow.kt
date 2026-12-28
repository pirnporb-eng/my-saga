package dev.caraalink.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.format.DateFormat
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Keeps the weather fresh while the home screen can be seen. It comes from open-meteo.com, which is free and needs no account. */
object WeatherNow {
    private const val FRESH_MS = 20 * 60_000L
    private const val TOO_OLD_MS = 3 * 60 * 60_000L
    private const val RETRY_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var last: Weather? = null
    private var readAt = 0L
    private var nextTry = 0L

    /** Where to ask. The preview build puts a pretend one here. */
    internal var site = "https://api.open-meteo.com"

    /** The last known weather, or null when there is none or it is hours old. */
    fun get(now: Long = SystemClock.elapsedRealtime()): Weather? = last?.takeIf { now - readAt < TOO_OLD_MS }

    /** Called every second. It only goes online when the weather is getting old. */
    fun refresh(context: Context) {
        val now = SystemClock.elapsedRealtime()
        if (now < nextTry) return
        nextTry = now + RETRY_MS
        val place = lastPlace(context) ?: return
        val hour = SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h a", Locale.ENGLISH)
        worker.execute {
            val weather = runCatching { Weather.read(download(addressFor(place.latitude, place.longitude))) { hour.format(Date(it * 1_000)) } }.getOrNull()
            main.post {
                if (weather == null) return@post
                last = weather
                readAt = SystemClock.elapsedRealtime()
                nextTry = readAt + FRESH_MS
            }
        }
    }

    /** Only the area is sent, rounded to about 10 km, never the exact place. */
    internal fun addressFor(latitude: Double, longitude: Double) = String.format(
        Locale.ROOT,
        "%s/v1/forecast?latitude=%.1f&longitude=%.1f&current=temperature_2m,weather_code,is_day&hourly=precipitation_probability&forecast_hours=14&timeformat=unixtime",
        site, latitude, longitude,
    )

    private fun lastPlace(context: Context): Location? {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        val locations = context.getSystemService(LocationManager::class.java)
        return runCatching { locations.getProviders(true).mapNotNull(locations::getLastKnownLocation).maxByOrNull { it.time } }.getOrNull()
    }

    private fun download(address: String): String {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("No weather: ${connection.responseCode}")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
