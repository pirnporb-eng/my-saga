package dev.caraalink.radio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import app.mysaga.looks.Fonts
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Loads each station's logo from its own site once, and keeps it on the phone. Until then the name stands on a coloured tile. */
object StationLogos {
    private const val SIZE = 384
    private const val BIGGEST_FILE = 5_000_000
    private val COLORS = listOf("#F0562B", "#0E7FD6", "#1FA653", "#7A35E8", "#DA2A6B")

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val ready = mutableMapOf<String, Bitmap>()
    private val asked = mutableSetOf<String>()

    /** The logo, or null while it isn't there yet. */
    fun of(context: Context, station: Station): Drawable? = ready[station.name]?.let { BitmapDrawable(context.resources, it) }

    /** The logo, or the name on a coloured tile. */
    fun tile(context: Context, station: Station): Drawable = of(context, station) ?: BitmapDrawable(context.resources, nameTile(station))

    /** Fetches the missing logos. [onLogo] is called on the main thread for each one that arrives. */
    fun load(context: Context, onLogo: (Station) -> Unit) {
        val app = context.applicationContext
        for (station in STATIONS) {
            if (station.name in ready || !asked.add(station.name)) continue
            worker.execute {
                val logo = runCatching { read(app, station) }.getOrNull()
                main.post {
                    asked -= station.name
                    if (logo == null) return@post
                    ready[station.name] = logo
                    onLogo(station)
                }
            }
        }
    }

    private fun read(context: Context, station: Station): Bitmap? {
        val file = File(File(context.cacheDir, "logos").apply { mkdirs() }, "${station.logo.hashCode()}.img")
        if (!file.exists()) {
            val bytes = download(station.logo)
            if (BitmapFactory.decodeByteArray(bytes, 0, bytes.size) == null) return null
            file.writeBytes(bytes)
        }
        return BitmapFactory.decodeFile(file.path)?.let(::onTile)
    }

    private fun download(address: String): ByteArray {
        val connection = URL(address).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("No logo: ${connection.responseCode}")
            if (connection.contentLength > BIGGEST_FILE) throw IOException("The logo is too big")
            return connection.inputStream.use { it.readBytes() }
        } finally {
            connection.disconnect()
        }
    }

    /** A square logo fills the tile. A wide one stands in the middle of a white tile. */
    private fun onTile(logo: Bitmap): Bitmap {
        val square = logo.width in (logo.height * 9 / 10)..(logo.height * 11 / 10)
        val scale = SIZE * (if (square) 1f else 0.82f) / maxOf(logo.width, logo.height)
        val flat = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply {
            drawColor(Color.WHITE)
            val place = Matrix().apply {
                setScale(scale, scale)
                postTranslate((SIZE - logo.width * scale) / 2, (SIZE - logo.height * scale) / 2)
            }
            drawBitmap(logo, place, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return round(flat)
    }

    private fun nameTile(station: Station): Bitmap {
        val flat = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Fonts.title
            textAlign = Paint.Align.CENTER
            textSize = 100f
            textSize = minOf(130f, 100f * SIZE * 0.8f / measureText(station.name))
        }
        Canvas(flat).apply {
            drawColor(Color.parseColor(COLORS[STATIONS.indexOf(station).coerceAtLeast(0) % COLORS.size]))
            drawText(station.name, SIZE / 2f, SIZE / 2f - (words.ascent() + words.descent()) / 2, words)
        }
        return round(flat)
    }

    private fun round(flat: Bitmap): Bitmap {
        val tile = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(flat, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(tile).drawRoundRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), SIZE * 0.23f, SIZE * 0.23f, paint)
        return tile
    }
}
