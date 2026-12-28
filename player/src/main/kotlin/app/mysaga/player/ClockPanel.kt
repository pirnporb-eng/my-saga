package app.mysaga.player

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The time, large enough to read at a glance. */
class ClockPanel(context: Context) : LinearLayout(context) {
    private val clock = ClockView(context)
    private val date = context.label("", 28f, Colors.MUTED, "sans-serif-light")

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        addView(clock, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(date, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        refresh()
    }

    fun refresh() {
        clock.show(clockTime(context))
        date.text = SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(Date())
    }
}
