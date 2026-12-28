package dev.caraalink.meter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.TextView
import dev.caraalink.R

/**
 * Puts the meter on top of whatever the car screen shows, with one button to switch.
 * Android Auto keeps running underneath, so music and navigation voice don't stop.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class MeterLayer(
    context: Context,
    screenBelow: View,
    private var meterShown: Boolean,
    private val onSwitched: (Boolean) -> Unit,
) : FrameLayout(context) {

    private val meter = MeterView(context).apply {
        // Take every touch, so taps on the meter don't reach Android Auto below.
        setOnTouchListener { _, _ -> true }
    }
    private val button = TextView(context).apply {
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        setPadding(dp(14), dp(14), dp(14), dp(14))
        minWidth = dp(64)
        background = GradientDrawable().apply { setColor(Color.parseColor("#D90D9488")); cornerRadius = dp(14).toFloat() }
        setOnClickListener {
            meterShown = !meterShown
            update()
            onSwitched(meterShown)
        }
    }

    init {
        addView(screenBelow, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(meter, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(button, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.LEFT).apply { setMargins(dp(8), dp(8), dp(8), dp(8)) })
        update()
    }

    private fun update() {
        meter.visibility = if (meterShown) View.VISIBLE else View.GONE
        button.setText(if (meterShown) R.string.meter_button_aa else R.string.meter_button_meter)
    }

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics,
    ).toInt()
}
