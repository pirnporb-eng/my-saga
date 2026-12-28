package app.mysaga.looks

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.DecelerateInterpolator

/** The big clock. When the minute changes, only the digits that changed roll up. */
class ClockView(context: Context, size: Int = 148) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Colors.TEXT
        textSize = context.dp(size).toFloat()
        typeface = Fonts.clock
    }
    private val rowHeight = context.dp(size * 132 / 148)
    private val tighter = context.dp(size * 5 / 148)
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
        requestLayout() // digits differ in width
        if (before.length != now.length) {
            progress = 1f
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
        val baseline = rowHeight * 0.9f
        var x = 0f
        for (i in now.indices) {
            val new = now[i].toString()
            val old = before.getOrNull(i)?.toString()
            if (progress < 1f && old != null && old != new) {
                paint.alpha = (255 * (1f - progress)).toInt()
                canvas.drawText(old, x, baseline - progress * rowHeight * 0.4f, paint)
                paint.alpha = (255 * progress).toInt()
                canvas.drawText(new, x, baseline + (1f - progress) * rowHeight * 0.45f, paint)
                paint.alpha = 255
            } else {
                canvas.drawText(new, x, baseline, paint)
            }
            x += widthOf(now[i])
        }
    }

    private fun widthOf(char: Char) = paint.measureText(char.toString()) - tighter

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val wanted = now.sumOf { widthOf(it).toDouble() }.toInt() + 2 * tighter
        setMeasuredDimension(resolveSize(wanted, widthSpec), rowHeight)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        roll?.cancel()
    }
}
