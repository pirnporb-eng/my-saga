package app.mysaga.player

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** One screen: what the player can do on the left, and the apps that can be opened on the right. */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show()
    }

    private fun show() {
        val report = column()
        report.addView(text("Saga Player Check", 24f, ACCENT))
        for (finding in PlayerReport(this).findings()) report.addView(row(finding))
        report.addView(button("Check again") { show() })

        val apps = column()
        apps.addView(text("Open an app", 24f, ACCENT))
        // The player's own home screen doesn't show added apps, so they can be opened from here.
        for ((name, open) in installedApps()) apps.addView(button(name) { start(open) })

        setContentView(LinearLayout(this).apply {
            setBackgroundColor(BACKGROUND)
            addView(scroll(report), LinearLayout.LayoutParams(0, MATCH_PARENT, 3f))
            addView(scroll(apps), LinearLayout.LayoutParams(0, MATCH_PARENT, 2f))
        })
    }

    private fun installedApps(): List<Pair<String, Intent>> {
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(launchable, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map { app ->
                val open = Intent(launchable)
                    .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                app.loadLabel(packageManager).toString() to open
            }
            .sortedBy { (name, _) -> name.lowercase() }
    }

    private fun start(app: Intent) {
        try {
            startActivity(app)
        } catch (error: RuntimeException) { // Not found, or the player doesn't allow it
            Toast.makeText(this, "This app can't be opened", Toast.LENGTH_LONG).show()
        }
    }

    // --- small helpers to build the screen ---

    private fun row(finding: Finding) = LinearLayout(this).apply {
        setPadding(0, dp(5), 0, dp(5))
        addView(text(finding.name, 16f, MUTED), LinearLayout.LayoutParams(0, WRAP_CONTENT, 2f))
        val color = when (finding.good) {
            true -> GOOD
            false -> BAD
            null -> Color.WHITE
        }
        addView(text(finding.value, 16f, color), LinearLayout.LayoutParams(0, WRAP_CONTENT, 3f))
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
    }

    private fun scroll(content: View) = ScrollView(this).apply { addView(content) }

    private fun text(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 16f
        setTextColor(Color.WHITE)
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private companion object {
        val BACKGROUND = Color.parseColor("#0A0E12")
        val ACCENT = Color.parseColor("#5EEAD4")
        val MUTED = Color.parseColor("#8AA3A8")
        val GOOD = Color.parseColor("#4ADE80")
        val BAD = Color.parseColor("#FBBF24")
    }
}
