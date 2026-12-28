package app.mysaga.player

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.appIcon
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.label
import app.mysaga.looks.onPress

/** Every app that can be opened. The player's own home screen hides added apps, so this page shows them. */
class AppsPage(context: Context, private val open: (App) -> Unit) : LinearLayout(context) {
    private val title = context.label("", 34, Colors.TEXT, Fonts.title)
    private val rows = context.column()

    /** Set while the user is choosing an app for a shortcut. */
    private var choose: ((App) -> Unit)? = null

    init {
        orientation = VERTICAL
        addView(title, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { setMargins(context.dp(32), context.dp(36), 0, context.dp(18)) })
        val list = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            rows.setPadding(context.dp(16), 0, context.dp(16), context.dp(16))
            addView(rows)
        }
        addView(list, LayoutParams(MATCH_PARENT, 0, 1f))
        stopChoosing()
    }

    /** The next app that is tapped goes to [chosen] instead of being opened. */
    fun startChoosing(question: String, chosen: (App) -> Unit) {
        title.text = question
        choose = chosen
    }

    fun stopChoosing() {
        title.text = "All apps"
        choose = null
    }

    fun show(apps: List<App>) {
        rows.removeAllViews()
        for (group in apps.chunked(COLUMNS)) {
            val row = LinearLayout(context)
            for (app in group) row.addView(tile(app), LayoutParams(0, MATCH_PARENT, 1f))
            // Empty places keep a short last row in line with the others.
            repeat(COLUMNS - group.size) { row.addView(View(context), LayoutParams(0, 1, 1f)) }
            rows.addView(row, LayoutParams(MATCH_PARENT, context.dp(164)))
        }
    }

    private fun tile(app: App) = context.column().apply {
        gravity = Gravity.CENTER_HORIZONTAL
        addView(context.appIcon(app.icon, 104), LayoutParams(context.dp(104), context.dp(104)))
        addView(context.label(app.name, 18, Colors.TEXT).apply {
            gravity = Gravity.CENTER
            setSingleLine()
            ellipsize = TextUtils.TruncateAt.END
            setShadowLayer(context.dp(3).toFloat(), 0f, context.dp(1).toFloat(), SHADOW)
            setPadding(context.dp(6), context.dp(10), context.dp(6), 0)
        }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        onPress { (choose ?: open)(app) }
    }

    private companion object {
        const val COLUMNS = 5
        val SHADOW = Color.parseColor("#80000000") // keeps names readable on the bright parts of the wallpaper
    }
}
