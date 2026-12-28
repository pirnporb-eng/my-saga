package app.mysaga.player

import android.content.Context
import android.widget.ScrollView

/** Everything that can be opened, in one list. */
class AppsPanel(context: Context, private val onHold: (Item) -> Unit) : ScrollView(context) {

    init {
        isVerticalScrollBarEnabled = false
        setPadding(context.dp(52), 0, context.dp(52), 0)
    }

    fun show(items: List<Item>) {
        removeAllViews()
        val rows = (items.size + COLUMNS - 1) / COLUMNS
        addView(context.tileRows(items, rows, rowHeight = context.dp(186), onHold = onHold))
    }
}
