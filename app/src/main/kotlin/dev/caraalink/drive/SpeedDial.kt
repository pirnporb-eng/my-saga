package dev.caraalink.drive

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.Choreographer
import android.view.View
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.Spring
import app.mysaga.looks.dp

/** A round speedometer. The GPS speaks once a second, and a spring moves the light smoothly in between. */
class SpeedDial(context: Context) : View(context), Choreographer.FrameCallback {
    private val spring = Spring(stiffness = 4f)
    private var speed: Int? = null
    private var moving = false
    private var lastFrame = 0L
    private val round = RectF()

    private val track = stroke(Color.parseColor("#33FFFFFF"))
    private val light = stroke(Color.WHITE)
    private val marks = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Colors.MUTED
        textSize = context.dp(17).toFloat()
        typeface = Fonts.text
        textAlign = Paint.Align.CENTER
    }
    private val number = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Colors.TEXT
        textSize = context.dp(132).toFloat()
        typeface = Fonts.clock
        textAlign = Paint.Align.CENTER
    }
    private val unit = Paint(marks).apply {
        textSize = context.dp(24).toFloat()
        typeface = Fonts.title
    }

    /** Null when the GPS is quiet. */
    fun show(kmh: Int?) {
        if (kmh == speed) return
        speed = kmh
        contentDescription = kmh?.let { "$it kilometres an hour" } ?: "Waiting for GPS"
        spring.start(spring.value, (kmh ?: 0).coerceIn(0, FASTEST).toFloat() / FASTEST, spring.speed)
        invalidate()
        if (!moving && isAttachedToWindow) {
            moving = true
            lastFrame = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    override fun doFrame(nanos: Long) {
        if (!moving) return
        val seconds = if (lastFrame == 0L) 1f / 60 else (nanos - lastFrame) / 1e9f
        lastFrame = nanos
        moving = !spring.step(seconds.coerceAtMost(0.1f))
        invalidate()
        if (moving) Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        val size = minOf(w, h) - track.strokeWidth
        val left = (w - size) / 2
        val top = (h - size) / 2 + context.dp(16) // the dial is open at the bottom, so it sits a little lower
        round.set(left, top, left + size, top + size)
        light.shader = LinearGradient(round.left, 0f, round.right, 0f, CALM, FAST, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawArc(round, START, SWEEP, false, track)
        val lit = SWEEP * spring.value.coerceIn(0f, 1f)
        if (lit > 0.5f) canvas.drawArc(round, START, lit, false, light)

        val middle = round.centerX()
        val inner = round.width() / 2 - context.dp(38)
        for (kmh in 0..FASTEST step 20) {
            val angle = Math.toRadians((START + SWEEP * kmh / FASTEST).toDouble())
            val x = middle + inner * Math.cos(angle).toFloat()
            val y = round.centerY() + inner * Math.sin(angle).toFloat()
            canvas.drawText(kmh.toString(), x, y - (marks.ascent() + marks.descent()) / 2, marks)
        }
        canvas.drawText(speed?.toString() ?: "--", middle, round.centerY() + context.dp(38), number)
        canvas.drawText(if (speed == null) "Waiting for GPS" else "km/h", middle, round.centerY() + context.dp(82), unit)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        moving = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    private fun stroke(shade: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.dp(16).toFloat()
        color = shade
    }

    private companion object {
        const val FASTEST = 180
        const val START = 140f
        const val SWEEP = 260f
        val CALM = Color.parseColor("#5AD7FF")
        val FAST = Color.parseColor("#FF5E7A")
    }
}
