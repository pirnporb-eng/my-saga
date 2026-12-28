package dev.caraalink.home

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.rounded
import dev.caraalink.BuildConfig
import dev.caraalink.link.CarScreenInfo
import dev.caraalink.settings.AppSettings

/** The last page: the theme, the home screen, what opens first, and a few facts about the connection. */
class CarSettingsPage(context: Context) : LinearLayout(context) {
    private val themes = ThemePicker(context) { AppSettings.setCarTheme(context, it) }

    init {
        orientation = VERTICAL
        val gap = context.dp(24)
        setPadding(gap, context.dp(36), gap, gap)
        addView(context.label("Settings", 34, Colors.TEXT, Fonts.title), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            setMargins(context.dp(8), 0, 0, context.dp(20))
        })
        addView(panel(themes).apply { setPadding(context.dp(14), context.dp(16), context.dp(14), context.dp(16)) })
        val straight = Switch(context, AppSettings.openAutoFirst(context))
        addView(panel(
            row("Home screen", HomeLookPicker(context, AppSettings.homeLook(context)) { AppSettings.setHomeLook(context, it) }),
            line(),
            row("Open Android Auto first", straight) {
                straight.flip()
                AppSettings.setOpenAutoFirst(context, straight.on)
            },
        ))
        addView(panel(
            row("Car screen", context.label("${CarScreenInfo.width} x ${CarScreenInfo.height}", 21, Colors.MUTED)),
            line(),
            row("My Saga", context.label(BuildConfig.VERSION_NAME, 21, Colors.MUTED)),
        ))
    }

    fun themeChanged() = themes.refresh()

    private fun panel(vararg rows: View) = context.column().apply {
        frost(30)
        setPadding(context.dp(26), 0, context.dp(26), 0)
        layoutParams = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = context.dp(18) }
        rows.forEach(::addView)
    }

    private fun row(name: String, end: View, press: (() -> Unit)? = null) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(MATCH_PARENT, context.dp(66))
        addView(context.label(name, 24, Colors.TEXT, Fonts.title), LayoutParams(0, WRAP_CONTENT, 1f))
        addView(end)
        if (press != null) {
            contentDescription = name
            setOnClickListener { press() }
        }
    }

    private fun line() = View(context).apply {
        setBackgroundColor(Colors.LINE)
        layoutParams = LayoutParams(MATCH_PARENT, context.dp(1).coerceAtLeast(1))
    }
}

/** A switch with a knob that slides over. */
private class Switch(context: Context, start: Boolean) : FrameLayout(context) {
    var on = start
        private set
    private val way = context.dp(34).toFloat()
    private val knob = View(context).apply { background = context.rounded(Colors.TEXT, 20) }

    init {
        layoutParams = LinearLayout.LayoutParams(context.dp(80), context.dp(46))
        addView(knob, LayoutParams(context.dp(38), context.dp(38)).apply { setMargins(context.dp(4), context.dp(4), 0, 0) })
        show()
        knob.translationX = if (on) way else 0f
    }

    fun flip() {
        on = !on
        show()
        knob.animate().translationX(if (on) way else 0f).setDuration(220).start()
    }

    private fun show() {
        background = context.rounded(if (on) GREEN else Colors.SELECTED, 23)
    }

    private companion object {
        val GREEN = android.graphics.Color.parseColor("#34C759")
    }
}
