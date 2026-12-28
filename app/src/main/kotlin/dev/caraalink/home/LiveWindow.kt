package dev.caraalink.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.R
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.picture
import app.mysaga.looks.rounded
import dev.caraalink.video.AaCarView

/** All of Android Auto as a small live picture. Its shape differs from the window's, so a dark, blurred copy fills the rest. A tap opens the real one. */
class LiveWindow(context: Context, open: () -> Unit) : FrameLayout(context) {
    private var auto: AaCarView? = null
    private val state = context.label("", 19, Colors.MUTED)
    private val waiting = context.column().apply {
        gravity = Gravity.CENTER
        addView(context.picture(R.drawable.tile_auto), LinearLayout.LayoutParams(context.dp(104), context.dp(104)))
        addView(context.label("Android Auto", 30, Colors.TEXT, Fonts.title), below(22))
        addView(state, below(9))
    }
    private val button = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        background = context.rounded(BLUE, 24)
        setPadding(context.dp(18), context.dp(10), context.dp(18), context.dp(10))
        addView(context.picture(R.drawable.ic_expand), LinearLayout.LayoutParams(context.dp(20), context.dp(20)))
        addView(context.label("Android Auto", 20, Colors.TEXT, Fonts.title), LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = context.dp(10) })
    }

    private val radius = context.dp(34).toFloat()
    private val behind = BlurredPicture()
    private val shape = Path()
    private val area = RectF()
    private val inside = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#141A24") }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(2).toFloat()
        color = Color.parseColor("#66FFFFFF")
    }

    init {
        setWillNotDraw(false)
        contentDescription = "Android Auto"
        addView(waiting, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        addView(button, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = context.dp(18)
            bottomMargin = context.dp(18)
        })
        onPress(open)
        showLive()
    }

    /** What to say while there is no picture. */
    fun say(words: String) = state.change(words)

    /** The Android Auto below the home screen, or null while it is closed. */
    fun show(view: AaCarView?) {
        auto?.onPicture = null
        auto = view
        view?.onPicture = {
            showLive()
            if (isShown) invalidate()
        }
        showLive()
        invalidate()
    }

    private fun showLive() {
        val live = auto?.hasPicture == true
        waiting.visibility = if (live) GONE else VISIBLE
        button.visibility = if (live) VISIBLE else GONE
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        area.set(0f, 0f, w.toFloat(), h.toFloat())
        shape.reset()
        shape.addRoundRect(area, radius, radius, Path.Direction.CW)
        area.inset(edge.strokeWidth / 2, edge.strokeWidth / 2)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRoundRect(area, radius, radius, inside)
        val live = auto
        if (live != null && live.hasPicture && live.width > 0) {
            canvas.save()
            canvas.clipPath(shape)
            val size = minOf(width / live.width.toFloat(), height / live.height.toFloat())
            behind.draw(canvas, live, width, height)
            canvas.translate((width - live.width * size) / 2, (height - live.height * size) / 2)
            canvas.scale(size, size)
            live.drawPicture(canvas)
            canvas.restore()
        }
        canvas.drawRoundRect(area, radius, radius, edge)
    }

    private fun below(gap: Int) = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(gap) }

    private companion object {
        val BLUE = Color.parseColor("#0A62F0")
    }
}
