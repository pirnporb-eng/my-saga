package dev.caraalink.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.SystemClock
import dev.caraalink.video.AaCarView

/** A dark, blurred copy of Android Auto. It is taken once a second and very small, so it costs almost nothing. */
class BlurredPicture {
    private val small = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
    private val pixels = IntArray(WIDTH * HEIGHT)
    private val place = RectF()
    private var takenAt = 0L
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0x73000000, PorterDuff.Mode.SRC_ATOP)
    }

    /** Fills the whole area and cuts off what doesn't fit. */
    fun draw(canvas: Canvas, auto: AaCarView, width: Int, height: Int) {
        val now = SystemClock.uptimeMillis()
        if (now - takenAt >= 1_000) {
            takenAt = now
            take(auto)
        }
        val size = maxOf(width / auto.width.toFloat(), height / auto.height.toFloat())
        val wide = auto.width * size
        val high = auto.height * size
        place.set((width - wide) / 2, (height - high) / 2, (width + wide) / 2, (height + high) / 2)
        canvas.drawBitmap(small, null, place, paint)
    }

    private fun take(auto: AaCarView) {
        auto.copyPicture(small)
        small.getPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
        repeat(3) { blur(pixels, WIDTH, HEIGHT) }
        small.setPixels(pixels, 0, WIDTH, 0, 0, WIDTH, HEIGHT)
    }

    companion object {
        private const val WIDTH = 48
        private const val HEIGHT = 27

        /** Every pixel becomes the average of itself and the pixels around it. */
        internal fun blur(pixels: IntArray, width: Int, height: Int) {
            val before = pixels.copyOf()
            for (y in 0 until height) for (x in 0 until width) {
                var red = 0
                var green = 0
                var blue = 0
                var count = 0
                for (row in maxOf(0, y - 2)..minOf(height - 1, y + 2)) for (column in maxOf(0, x - 2)..minOf(width - 1, x + 2)) {
                    val color = before[row * width + column]
                    red += color shr 16 and 255
                    green += color shr 8 and 255
                    blue += color and 255
                    count++
                }
                pixels[y * width + x] = (255 shl 24) or (red / count shl 16) or (green / count shl 8) or (blue / count)
            }
        }
    }
}
