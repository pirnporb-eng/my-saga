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
 * already blurred wallpaper. The glass is the piece of it that lies behind the view, painted once
 * into a picture. While things move, only that picture has to be copied.
 */
private class Glass(private val view: View, private val radius: Float) : Drawable() {
    private var pane: Bitmap? = null
    private var paneX = 0f
    private var paneY = 0f

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val (x, y) = placeOnScreen()
        val ready = pane?.takeIf { it.width == bounds.width() && it.height == bounds.height() && x == paneX && y == paneY }
        canvas.drawBitmap(ready ?: paint(x, y), 0f, 0f, null)
    }

    private fun paint(x: Float, y: Float): Bitmap {
        val picture = Bitmap.createBitmap(bounds.width(), bounds.height(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val area = RectF(bounds)

        val wallpaper = BlurredWallpaper.get(view.context)
        val screen = view.resources.displayMetrics
        val place = Matrix()
        place.setScale(screen.widthPixels / wallpaper.width.toFloat(), screen.heightPixels / wallpaper.height.toFloat())
        place.postTranslate(-x, -y)
        val behind = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        behind.shader = BitmapShader(wallpaper, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(place) }
        canvas.drawRoundRect(area, radius, radius, behind)

        val milk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2BFFFFFF") }
        canvas.drawRoundRect(area, radius, radius, milk)

        // Light falls on the glass from above.
        val light = intArrayOf(Color.parseColor("#80FFFFFF"), Color.parseColor("#14FFFFFF"), Color.parseColor("#33FFFFFF"))
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = view.context.dp(2).toFloat()
            shader = LinearGradient(0f, 0f, 0f, area.bottom, light, floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
        area.inset(edge.strokeWidth / 2, edge.strokeWidth / 2)
        canvas.drawRoundRect(area, radius, radius, edge)

        pane = picture
        paneX = x
        paneY = y
        return picture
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
