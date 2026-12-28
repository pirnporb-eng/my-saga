package app.mysaga.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View

/** Makes the view look like frosted glass over the wallpaper. */
fun View.frost(radius: Int) {
    background = Glass(this, context.dp(radius).toFloat())
}

/**
 * Frosted glass. Blurring the screen live is far too slow for this player, so the app carries a second,
 * already blurred wallpaper. The glass shows the piece of it that lies behind the view.
 */
private class Glass(private val view: View, private val radius: Float) : Drawable() {
    private val blurred = BlurredWallpaper.get(view.context)
    private val behind = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val milk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2BFFFFFF") }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = view.context.dp(2).toFloat()
    }
    private val area = RectF()
    private val rim = RectF()

    override fun onBoundsChange(bounds: Rect) {
        area.set(bounds)
        val half = edge.strokeWidth / 2
        rim.set(area.left + half, area.top + half, area.right - half, area.bottom - half)
        // Light falls on the glass from above.
        val light = intArrayOf(Color.parseColor("#80FFFFFF"), Color.parseColor("#14FFFFFF"), Color.parseColor("#33FFFFFF"))
        edge.shader = LinearGradient(0f, 0f, 0f, area.bottom, light, floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
    }

    override fun draw(canvas: Canvas) {
        val screen = view.resources.displayMetrics
        val place = Matrix()
        place.setScale(screen.widthPixels / blurred.width.toFloat(), screen.heightPixels / blurred.height.toFloat())
        val (x, y) = placeOnScreen()
        place.postTranslate(-x, -y)
        behind.shader = BitmapShader(blurred, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(place) }

        canvas.drawRoundRect(area, radius, radius, behind)
        canvas.drawRoundRect(area, radius, radius, milk)
        canvas.drawRoundRect(rim, radius, radius, edge)
    }

    /** Where the view is when nothing is moving. */
    private fun placeOnScreen(): Pair<Float, Float> {
        var x = 0f
        var y = 0f
        var at: View? = view
        while (at != null) {
            x += at.left
            y += at.top
            at = at.parent as? View
        }
        return x to y
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit

    @Deprecated("Android still asks for it")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private object BlurredWallpaper {
    private var picture: Bitmap? = null

    fun get(context: Context) = picture
        ?: BitmapFactory.decodeResource(context.resources, R.drawable.wallpaper_soft).also { picture = it }
}
