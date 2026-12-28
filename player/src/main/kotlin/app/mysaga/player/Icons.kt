package app.mysaga.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Makes the square icons. Each one is painted once into a picture,
 * because moving a picture is far less work for the player than painting the shapes again.
 */
class Icons(context: Context) {
    private val size = context.dp(112)

    fun home() = own("#3A4654", "#1B222B") { house() }
    fun auto() = own("#2F80ED", "#0F3F93") { arrow() }
    fun apps() = own("#4B5A6B", "#222B36") { grid() }
    fun clock() = own("#E8833A", "#A3441A") { clockFace() }
    fun check() = own("#1FA37A", "#0B5A47") { tick() }

    /** Other apps keep their own icon, on a tile of the same shape. */
    fun app(icon: Drawable): Bitmap = tile("#2A323C", "#151A21") {
        val edge = size / 5
        icon.setBounds(edge, edge, size - edge, size - edge)
        icon.draw(this)
    }

    private fun own(top: String, bottom: String, glyph: Glyph.() -> Unit) =
        tile(top, bottom) { Glyph(this, size / 100f).glyph() }

    private fun tile(top: String, bottom: String, content: Canvas.() -> Unit): Bitmap {
        val picture = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val s = size.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, s, Color.parseColor(top), Color.parseColor(bottom), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(0f, 0f, s, s), s * 0.17f, s * 0.17f, paint)
        canvas.content()
        return picture
    }

    /** White line drawings, on a square of 100 by 100. */
    private class Glyph(private val canvas: Canvas, scale: Float) {
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

        init {
            canvas.scale(scale, scale)
        }

        fun house() = lines(26f to 50f, 50f to 28f, 74f to 50f).also {
            lines(33f to 46f, 33f to 72f, 67f to 72f, 67f to 46f)
        }

        fun arrow() {
            val shape = Path()
            shape.moveTo(50f, 24f)
            shape.lineTo(73f, 75f)
            shape.lineTo(50f, 64f)
            shape.lineTo(27f, 75f)
            shape.close()
            canvas.drawPath(shape, fill)
        }

        fun grid() {
            for (x in 0..2) for (y in 0..2) {
                val left = 28f + x * 17f
                val top = 28f + y * 17f
                canvas.drawRoundRect(RectF(left, top, left + 10f, top + 10f), 2.5f, 2.5f, fill)
            }
        }

        fun clockFace() {
            canvas.drawCircle(50f, 50f, 25f, line)
            lines(50f to 35f, 50f to 50f, 60f to 57f)
        }

        fun tick() {
            canvas.drawCircle(50f, 50f, 25f, line)
            lines(39f to 51f, 47f to 59f, 62f to 42f)
        }

        private fun lines(vararg points: Pair<Float, Float>) {
            val path = Path()
            points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            canvas.drawPath(path, line)
        }
    }
}
