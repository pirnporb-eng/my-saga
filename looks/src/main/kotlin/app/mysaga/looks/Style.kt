package app.mysaga.looks

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/** The colours of the app, in one place. */
object Colors {
    val TEXT = Color.WHITE
    val MUTED = Color.parseColor("#D9FFFFFF")
    val SELECTED = Color.parseColor("#52FFFFFF")
    val LINE = Color.parseColor("#24FFFFFF")
    val GOOD = Color.parseColor("#7CF29A")
    val BAD = Color.parseColor("#FFD35C")
}

/** The fonts. Loaded once, because reading them from the app's files takes time. */
object Fonts {
    lateinit var clock: Typeface
    lateinit var title: Typeface
    lateinit var text: Typeface

    fun load(context: Context) {
        if (::clock.isInitialized) return
        val files = context.applicationContext.assets
        clock = Typeface.createFromAsset(files, "fonts/clock.ttf")
        title = Typeface.createFromAsset(files, "fonts/title.ttf")
        text = Typeface.createFromAsset(files, "fonts/text.ttf")
    }
}

/**
 * A length from the design, which was drawn 600 high. On another screen everything grows or shrinks with it,
 * so the layout stays the same whatever size the player says it has.
 */
fun Context.dp(value: Int): Int {
    val screen = resources.displayMetrics
    return (value * minOf(screen.heightPixels, screen.widthPixels) / 600f + 0.5f).toInt()
}

fun Context.label(value: String, size: Int, color: Int, font: Typeface = Fonts.text) = TextView(this).apply {
    text = value
    setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(size).toFloat())
    setTextColor(color)
    typeface = font
    includeFontPadding = false
}

fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

fun Context.picture(picture: Int) = ImageView(this).apply { setImageResource(picture) }

/** Another app's icon, on a white tile of the same shape as My Saga's own icons. */
fun Context.appIcon(icon: Drawable, size: Int) = ImageView(this).apply {
    val edge = dp(size) * 17 / 100
    setBackgroundResource(R.drawable.plate)
    setPadding(edge, edge, edge, edge)
    setImageDrawable(icon)
}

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
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.sizeTo(1f, 300, OvershootInterpolator(2.5f))
        }
        false // the click still has to happen
    }
}

private fun View.sizeTo(scale: Float, millis: Long, curve: TimeInterpolator) {
    animate().scaleX(scale).scaleY(scale).setDuration(millis).setInterpolator(curve).start()
}

/** Slides the view up into place. [order] makes a group arrive one after the other. */
fun View.arrive(order: Int) {
    alpha = 0f
    translationY = context.dp(40).toFloat()
    animate().alpha(1f).translationY(0f)
        .setStartDelay(70L * order).setDuration(480).setInterpolator(DecelerateInterpolator(2.4f))
        .withLayer()
        .withEndAction { animate().setStartDelay(0) } // or every later press would wait too
        .start()
}
