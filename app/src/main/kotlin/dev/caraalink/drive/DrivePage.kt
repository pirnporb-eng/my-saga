package dev.caraalink.drive

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.rounded
import dev.caraalink.home.GpsSpeed
import dev.caraalink.home.change
import java.util.Locale

/** The speedometer page: the dial, this drive, trips A and B, and the odometer. */
class DrivePage(context: Context) : LinearLayout(context) {
    private val dial = SpeedDial(context)
    private val distance = value()
    private val time = value()
    private val average = value()
    private val fastest = value()
    private val tripA = value(30)
    private val tripB = value(30)
    private val odometer = value(30)
    private val odometerHint = context.label("", 17, Colors.MUTED)

    init {
        val gap = context.dp(24)
        setPadding(gap, context.dp(72), gap, gap)
        addView(context.column().apply {
            frost(38)
            val edge = context.dp(18)
            setPadding(edge, edge, edge, edge)
            addView(dial, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }, LayoutParams(0, MATCH_PARENT, 1.05f))

        addView(context.column().apply {
            addView(panel().apply {
                addView(context.label("This drive", 18, Colors.MUTED))
                addView(pair("Distance", distance, "Time", time))
                addView(pair("Average", average, "Top speed", fastest))
            }, LayoutParams(MATCH_PARENT, 0, 1.75f))
            addView(LinearLayout(context).apply {
                addView(trip("Trip A", tripA) { TripMeter.resetA(context) }, LayoutParams(0, MATCH_PARENT, 1f))
                addView(trip("Trip B", tripB) { TripMeter.resetB(context) }, LayoutParams(0, MATCH_PARENT, 1f).apply { leftMargin = context.dp(14) })
            }, LayoutParams(MATCH_PARENT, 0, 1.45f).apply { topMargin = context.dp(14) })
            addView(panel().apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(context.column().apply {
                    addView(context.label("Odometer", 20, Colors.TEXT, Fonts.title))
                    addView(odometerHint, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
                }, LayoutParams(0, WRAP_CONTENT, 1f))
                addView(odometer)
            }, LayoutParams(MATCH_PARENT, 0, 0.85f).apply { topMargin = context.dp(14) })
        }, LayoutParams(0, MATCH_PARENT, 1f).apply { leftMargin = context.dp(18) })
        refresh()
    }

    /** Called every second while the home screen can be seen. */
    fun refresh() {
        val now = TripMeter.trips(context)
        dial.show(GpsSpeed.kmh())
        distance.change(km(now.drive))
        time.change(clock(now.driveTime))
        average.change("${now.averageKmh} km/h")
        fastest.change("${(now.topSpeed * 3.6f).toInt()} km/h")
        tripA.change(km(now.a))
        tripB.change(km(now.b))
        odometer.change(now.odometer?.let { String.format(Locale.ENGLISH, "%,d km", (it / 1000).toLong()) } ?: "Not set")
        odometerHint.change(if (now.odometer == null) "Set it on your phone" else "Counted by GPS")
    }

    private fun trip(name: String, metres: TextView, reset: () -> Unit) = panel().apply {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(context.label(name, 20, Colors.TEXT, Fonts.title), LayoutParams(0, WRAP_CONTENT, 1f))
            addView(ResetButton(context) { reset(); refresh() })
        })
        addView(View(context), LayoutParams(1, 0, 1f))
        addView(metres)
    }

    private fun pair(name1: String, value1: TextView, name2: String, value2: TextView) = LinearLayout(context).apply {
        layoutParams = LayoutParams(MATCH_PARENT, 0, 1f)
        gravity = Gravity.BOTTOM
        addView(named(name1, value1), LayoutParams(0, WRAP_CONTENT, 1f))
        addView(named(name2, value2), LayoutParams(0, WRAP_CONTENT, 1f))
    }

    private fun named(name: String, value: TextView) = context.column().apply {
        addView(value)
        addView(context.label(name, 16, Colors.MUTED), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(3) })
    }

    private fun panel() = context.column().apply {
        frost(30)
        setPadding(context.dp(20), context.dp(15), context.dp(20), context.dp(15))
    }

    private fun value(size: Int = 25, font: Typeface = Fonts.title) = context.label("", size, Colors.TEXT, font)

    companion object {
        /** One decimal, like a car's trip meter, and it simply goes on past 999.9. */
        internal fun km(metres: Double) = String.format(Locale.ENGLISH, "%,.1f km", kotlin.math.floor(metres / 100) / 10)

        internal fun clock(millis: Long): String {
            val minutes = millis / 60_000
            return if (minutes < 60) "$minutes min" else "${minutes / 60} h ${minutes % 60} min"
        }
    }
}

/** Asks once more before it clears a trip, because a bump in the road can press it too. */
private class ResetButton(context: Context, private val reset: () -> Unit) : TextView(context) {
    private var sure = false
    private val forget = Runnable { ask(false) }

    init {
        setTextColor(Colors.TEXT)
        typeface = Fonts.title
        includeFontPadding = false
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, context.dp(17).toFloat())
        setPadding(context.dp(16), context.dp(11), context.dp(16), context.dp(11))
        ask(false)
        onPress {
            removeCallbacks(forget)
            if (sure) reset() else postDelayed(forget, 3_000)
            ask(!sure)
        }
    }

    private fun ask(now: Boolean) {
        sure = now
        text = if (now) "Sure?" else "Reset"
        background = context.rounded(if (now) RED else Colors.SELECTED, 20)
    }

    private companion object {
        val RED = android.graphics.Color.parseColor("#E5383B")
    }
}
