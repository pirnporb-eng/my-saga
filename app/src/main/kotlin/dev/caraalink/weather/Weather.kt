package dev.caraalink.weather

import app.mysaga.looks.R
import org.json.JSONObject
import kotlin.math.roundToInt

/** The weather where the car is. [rain] says when rain is likely, for example "Rain around 5 PM". */
data class Weather(val degrees: Int, val sky: String, val picture: Int, val rain: String) {
    companion object {
        private const val LIKELY = 50 // percent
        private const val HOURS_AHEAD = 12

        /** Reads the answer of open-meteo.com. [hour] writes a time in seconds as the driver reads it. */
        fun read(answer: String, hour: (Long) -> String): Weather {
            val all = JSONObject(answer)
            val now = all.getJSONObject("current")
            val code = now.getInt("weather_code")
            val hours = all.getJSONObject("hourly")
            val times = hours.getJSONArray("time")
            val chances = hours.getJSONArray("precipitation_probability")
            val rainAt = (0 until minOf(times.length(), HOURS_AHEAD + 1))
                .firstOrNull { times.getLong(it) > now.getLong("time") && chances.optInt(it) >= LIKELY }
            return Weather(
                degrees = now.getDouble("temperature_2m").roundToInt(),
                sky = skyOf(code),
                picture = pictureOf(code, day = now.getInt("is_day") == 1),
                rain = when {
                    isWet(code) -> "Take care on wet roads"
                    rainAt != null -> "Rain around " + hour(times.getLong(rainAt))
                    else -> "No rain expected soon"
                },
            )
        }

        private fun isWet(code: Int) = code in 51..67 || code in 80..82 || code >= 95

        /** The numbers are the weather codes of the World Meteorological Organization. */
        internal fun skyOf(code: Int) = when (code) {
            0, 1 -> "Clear"
            2 -> "Partly cloudy"
            3 -> "Cloudy"
            in 45..48 -> "Fog"
            in 51..57 -> "Light rain"
            61, 66, 80 -> "Light rain"
            65, 82 -> "Heavy rain"
            63, 67, 81 -> "Rain"
            in 71..77, 85, 86 -> "Snow"
            in 95..99 -> "Thunderstorm"
            else -> "Weather"
        }

        private fun pictureOf(code: Int, day: Boolean) = when (code) {
            0, 1 -> if (day) R.drawable.weather_sun else R.drawable.weather_moon
            2 -> if (day) R.drawable.weather_cloud_sun else R.drawable.weather_cloud_moon
            in 45..48 -> R.drawable.weather_fog
            in 51..67, in 80..82 -> R.drawable.weather_rain
            in 71..77, 85, 86 -> R.drawable.weather_snow
            in 95..99 -> R.drawable.weather_storm
            else -> R.drawable.weather_cloud
        }
    }
}
