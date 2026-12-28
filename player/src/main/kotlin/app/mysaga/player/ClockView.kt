package app.mysaga.player

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.view.animation.DecelerateInterpolator

/** The big clock. When the minute changes, only the digits that changed roll up. */
class ClockView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Colors.TEXT
        textSize = context.dp(210).toFloat()
        typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }
    private val digitWidth = paint.measureText("0")
    private val rowHeight = context.dp(214)
    private var now = ""
    private var before = ""
    private var progress = 1f
    private var roll: ValueAnimator? = null

    fun show(time: String) {
        if (time == now) return
        before = now
        now = time
        contentDescription = time
        roll?.cancel()
        if (before.length != now.length) {
            progress = 1f
            requestLayout()
            invalidate()
            return
        }
        roll = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 600
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val baseline = rowHeight * 0.84f
        var x = 0f
        for (i in now.indices) {
            val new = now[i].toString()
            val old = before.getOrNull(i)?.toString()
            if (progress < 1f && old != null && old != new) {
                paint.alpha = (255 * (1f - progress)).toInt()
                canvas.drawText(old, x, baseline - progress * rowHeight * 0.45f, paint)
                paint.alpha = (255 * progress).toInt()
                canvas.drawText(new, x, baseline + (1f - progress) * rowHeight * 0.45f, paint)
                paint.alpha = 255
            } else {
                canvas.drawText(new, x, baseline, paint)
            }
            x += widthOf(now[i])
        }
    }

    private fun widthOf(char: Char) = if (char.isDigit()) digitWidth else paint.measureText(char.toString())

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val wanted = now.sumOf { widthOf(it).toDouble() }.toInt() + 1
        setMeasuredDimension(resolveSize(wanted, widthSpec), rowHeight)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        roll?.cancel()
    }
}
