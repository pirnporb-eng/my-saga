package app.mysaga.player

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast

/** Every app that can be opened. The player's own home screen hides added apps, so this page shows them. */
class AppsPage(context: Context) : ScrollView(context) {

    private class App(val name: String, val icon: Drawable, val open: Intent)

    private val screen = Handler(Looper.getMainLooper())
    private val rows = context.column()

    init {
        isVerticalScrollBarEnabled = false
        rows.setPadding(context.dp(36), context.dp(24), context.dp(36), context.dp(12))
        addView(rows)
    }

    /** Reading names and icons is slow work, so it happens away from the screen's own thread. */
    fun load() {
        Thread {
            val apps = findApps()
            // Not View.post: before Android 7 that loses work sent before the view is on screen.
            screen.post { show(apps) }
        }.start()
    }

    private fun findApps(): List<App> {
        val packages = context.packageManager
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages.queryIntentActivities(launchable, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map { app ->
                val open = Intent(launchable)
                    .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                App(app.loadLabel(packages).toString(), app.loadIcon(packages), open)
            }
            .sortedBy { it.name.lowercase() }
    }

    private fun show(apps: List<App>) {
        rows.removeAllViews()
        for (group in apps.chunked(COLUMNS)) {
            val row = LinearLayout(context)
            for (app in group) row.addView(tile(app), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            // Empty places keep a short last row in line with the others.
            repeat(COLUMNS - group.size) { row.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) }
            rows.addView(row, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun tile(app: App) = context.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(context.dp(8), context.dp(14), context.dp(8), context.dp(14))
        addView(ImageView(context).apply { setImageDrawable(app.icon) }, LinearLayout.LayoutParams(context.dp(72), context.dp(72)))
        addView(context.label(app.name, 17f, Colors.TEXT).apply {
            gravity = Gravity.CENTER
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            setPadding(0, context.dp(8), 0, 0)
        })
        onPress { open(app, this) }
    }

    /** The app grows out of its own icon. */
    private fun open(app: App, from: View) {
        val grow = ActivityOptions.makeScaleUpAnimation(from, 0, 0, from.width, from.height)
        try {
            context.startActivity(app.open, grow.toBundle())
        } catch (error: RuntimeException) { // Not found, or the player doesn't allow it
            Toast.makeText(context, "This app can't be opened", Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val COLUMNS = 5
    }
}
