package app.mysaga.player

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView

/** The colours of the app, in one place. */
object Colors {
    val ACCENT = Color.parseColor("#5EEAD4")
    val TEXT = Color.parseColor("#F4F8F8")
    val MUTED = Color.parseColor("#9DB2B7")
    val CARD = Color.parseColor("#1A2B33")
    val PILL = Color.parseColor("#17423F")
    val GOOD = Color.parseColor("#6EE7A0")
    val BAD = Color.parseColor("#FBBF24")
}

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun Context.label(value: String, size: Float, color: Int, font: String = "sans-serif") = TextView(this).apply {
    text = value
    textSize = size
    setTextColor(color)
    typeface = Typeface.create(font, Typeface.NORMAL)
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.rounded(color: Int, radius: Int) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

/**
 * The view sinks a little under the finger and springs back.
 * Only its size on screen changes, which the graphics chip does without drawing the view again.
 */
fun View.onPress(action: () -> Unit) {
    setOnClickListener { action() }
    setOnTouchListener { view, event ->
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> view.sizeTo(0.95f, 90, DecelerateInterpolator())
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.sizeTo(1f, 260, OvershootInterpolator(2.5f))
        }
        false // the click still has to happen
    }
}

private fun View.sizeTo(scale: Float, millis: Long, curve: android.animation.TimeInterpolator) {
    animate().scaleX(scale).scaleY(scale).setDuration(millis).setInterpolator(curve).start()
}

/** Slides the view up into place. [order] makes a group arrive one after the other. */
fun View.arrive(order: Int) {
    alpha = 0f
    translationY = context.dp(36).toFloat()
    animate().alpha(1f).translationY(0f)
        .setStartDelay(60L * order).setDuration(420).setInterpolator(DecelerateInterpolator(2.2f))
        .withLayer()
        .withEndAction { animate().setStartDelay(0) } // or every later press would wait too
        .start()
}
