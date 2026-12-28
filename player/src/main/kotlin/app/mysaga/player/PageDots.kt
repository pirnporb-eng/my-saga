package app.mysaga.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** One dot for each page, and a bright one that travels with the pages. */
class PageDots(context: Context) : View(context) {
    var count = 1
        set(value) {
            field = value
            invalidate()
        }
    var position = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val gap = context.dp(20).toFloat()
    private val radius = context.dp(4).toFloat()
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Colors.LINE }
    private val bright = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Colors.ACCENT }

    override fun onDraw(canvas: Canvas) {
        if (count < 2) return
        val left = (width - (count - 1) * gap) / 2
        val middle = height / 2f
        for (i in 0 until count) canvas.drawCircle(left + i * gap, middle, radius, dim)
        canvas.drawCircle(left + position.coerceIn(0f, count - 1f) * gap, middle, radius * 1.25f, bright)
    }
}
