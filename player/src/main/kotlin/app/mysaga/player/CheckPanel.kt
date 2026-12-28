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

/** What this player can do, and how smoothly it moved just now. */
class CheckPanel(private val activity: Activity) : ScrollView(activity) {
    private val smooth = activity.label("Swipe between the pages to measure", 17f, Colors.TEXT)
    private val results = activity.column()
    private val screen = Handler(Looper.getMainLooper())

    init {
        isVerticalScrollBarEnabled = false
        val content = activity.column().apply {
            setPadding(activity.dp(52), activity.dp(16), activity.dp(52), activity.dp(12))
            addView(row("Smoothness", smooth))
            addView(results)
            addView(activity.label("Check again", 19f, Colors.ACCENT).apply {
                gravity = Gravity.CENTER
                background = activity.rounded(Colors.CARD, 18)
                setPadding(0, activity.dp(14), 0, activity.dp(14))
                onPress { load() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(12) })
        }
        addView(content)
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
            results.addView(row(finding.name, activity.label(finding.value, 17f, color)))
        }
    }

    private fun row(name: String, value: View) = LinearLayout(activity).apply {
        setPadding(0, activity.dp(5), 0, activity.dp(5))
        addView(activity.label(name, 17f, Colors.MUTED), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(value, LinearLayout.LayoutParams(0, WRAP_CONTENT, 2f))
    }
}
