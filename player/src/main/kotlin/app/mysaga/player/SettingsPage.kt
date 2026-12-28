package app.mysaga.player

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress

/** What this player can do, how smoothly it moved just now, and the way to the player's own settings. */
class SettingsPage(private val activity: Activity, openPlayerSettings: () -> Unit) : LinearLayout(activity) {
    private val screen = Handler(Looper.getMainLooper())
    private val smooth = activity.label("Swipe between the pages to measure", 20, Colors.TEXT)
    private val results = activity.column()

    init {
        orientation = VERTICAL
        setPadding(activity.dp(24), activity.dp(24), activity.dp(24), activity.dp(24))
        val head = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(activity.label("Player check", 34, Colors.TEXT, Fonts.title), LayoutParams(0, WRAP_CONTENT, 1f))
            addView(button("Check again", ::load))
            addView(button("Player settings", openPlayerSettings))
        }
        addView(head, LayoutParams(MATCH_PARENT, activity.dp(60)))
        val list = activity.column().apply {
            setPadding(activity.dp(28), activity.dp(14), activity.dp(28), activity.dp(14))
            addView(row("Smoothness", smooth))
            addView(results)
        }
        val card = ScrollView(activity).apply {
            frost(36)
            isVerticalScrollBarEnabled = false
            addView(list)
        }
        addView(card, LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = activity.dp(16) })
    }

    fun showSmoothness(result: String) {
        smooth.text = result
    }

    fun load() {
        Thread {
            val findings = PlayerReport(activity).findings()
            // Not View.post: before Android 7 that loses work sent before the view is on screen.
            screen.post { show(findings) }
        }.start()
    }

    private fun show(findings: List<Finding>) {
        results.removeAllViews()
        for (finding in findings) {
            val color = when (finding.good) {
                true -> Colors.GOOD
                false -> Colors.BAD
                null -> Colors.TEXT
            }
            results.addView(row(finding.name, activity.label(finding.value, 20, color)))
        }
    }

    private fun row(name: String, value: View) = activity.column().apply {
        val line = LinearLayout(activity)
        line.setPadding(0, activity.dp(13), 0, activity.dp(13))
        line.addView(activity.label(name, 20, Colors.TEXT), LayoutParams(0, WRAP_CONTENT, 1f))
        line.addView(value, LayoutParams(0, WRAP_CONTENT, 2f))
        addView(line)
        addView(View(activity).apply { setBackgroundColor(Colors.LINE) }, LayoutParams(MATCH_PARENT, 1))
    }

    private fun button(name: String, press: () -> Unit) = activity.label(name, 19, Colors.TEXT).apply {
        gravity = Gravity.CENTER
        frost(28)
        setPadding(activity.dp(24), 0, activity.dp(24), 0)
        layoutParams = LayoutParams(WRAP_CONTENT, activity.dp(56)).apply { leftMargin = activity.dp(12) }
        onPress(press)
    }
}
