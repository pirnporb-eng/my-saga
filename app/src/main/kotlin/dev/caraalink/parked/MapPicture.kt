package dev.caraalink.parked

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import dev.caraalink.BuildConfig
import dev.caraalink.R
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.tan

/**
 * A small map around the car, put together from OpenStreetMap's square pieces. It is made once for each parked spot and
 * then kept, as their rules ask: https://operations.osmfoundation.org/policies/tiles/
 */
object MapPicture {
    private const val WIDTH = 640
    const val HEIGHT = 320
    const val NOTICE_HEIGHT = 230 // Android cuts taller ones in a notification
    private const val PIECE = 256
    private const val ZOOM = 17

    /** The preview build puts a pretend one here. */
    internal var site = "https://tile.openstreetmap.org"

    fun save(context: Context, spot: ParkedSpot, file: File) {
        val (x, y) = pixelOf(spot.latitude, spot.longitude)
        val left = x - WIDTH / 2
        val top = y - HEIGHT / 2
        val map = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(map)
        for (column in pieces(left, WIDTH)) for (row in pieces(top, HEIGHT)) {
            canvas.drawBitmap(piece(column, row), (column * PIECE - left).toFloat(), (row * PIECE - top).toFloat(), null)
        }
        drawCar(context, canvas)
        // Written next to it first, so half a picture is never shown.
        val unfinished = File(file.path + ".new")
        unfinished.outputStream().use { map.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!unfinished.renameTo(file)) throw IOException("Can't keep the map")
    }

    /** The middle of the saved map, with its source written on it. */
    fun load(file: File, height: Int): Bitmap? {
        val whole = BitmapFactory.decodeFile(file.path) ?: return null
        val map = Bitmap.createBitmap(whole, 0, (whole.height - height) / 2, whole.width, height).copy(Bitmap.Config.ARGB_8888, true)
        drawSource(Canvas(map))
        return map
    }

    /** Where a place is on the map of the whole world, in pixels. */
    internal fun pixelOf(latitude: Double, longitude: Double): Pair<Int, Int> {
        val size = PIECE.toDouble() * (1 shl ZOOM)
        val x = (longitude + 180) / 360 * size
        val y = (1 - asinh(tan(latitude * PI / 180)) / PI) / 2 * size
        return floor(x).toInt() to floor(y).toInt()
    }

    /** The numbers of the pieces that cover [length] pixels from [start]. */
    internal fun pieces(start: Int, length: Int) = Math.floorDiv(start, PIECE)..Math.floorDiv(start + length - 1, PIECE)

    private fun piece(column: Int, row: Int): Bitmap {
        val connection = URL("$site/$ZOOM/$column/$row.png").openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "MySagaCarApp/${BuildConfig.VERSION_NAME}")
        connection.connectTimeout = 10_000
        connection.readTimeout = 10_000
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("No map: ${connection.responseCode}")
            return connection.inputStream.use(BitmapFactory::decodeStream) ?: throw IOException("Not a picture")
        } finally {
            connection.disconnect()
        }
    }

    private fun drawCar(context: Context, canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((color, size) in listOf("#401FA653" to 44f, "#FFFFFF" to 26f, "#1FA653" to 22f)) {
            paint.color = Color.parseColor(color)
            canvas.drawCircle(WIDTH / 2f, HEIGHT / 2f, size, paint)
        }
        val car = context.getDrawable(R.drawable.ic_car)?.mutate() ?: return
        car.setTint(Color.WHITE)
        car.setBounds(WIDTH / 2 - 14, HEIGHT / 2 - 14, WIDTH / 2 + 14, HEIGHT / 2 + 14)
        car.draw(canvas)
    }

    private fun drawSource(canvas: Canvas) {
        val words = "© OpenStreetMap contributors"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 15f }
        val wide = paint.measureText(words) + 12
        paint.color = Color.parseColor("#CCFFFFFF")
        canvas.drawRect(canvas.width - wide, canvas.height - 23f, canvas.width.toFloat(), canvas.height.toFloat(), paint)
        paint.color = Color.parseColor("#333333")
        canvas.drawText(words, canvas.width - wide + 6, canvas.height - 7f, paint)
    }
}
