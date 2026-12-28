package app.mysaga.player

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.ImageView
import android.widget.LinearLayout

const val COLUMNS = 4

/** A large icon with its name under it. */
fun Context.tile(item: Item, onHold: (Item) -> Unit): View = column().apply {
    gravity = Gravity.CENTER
    addView(picture(item), LinearLayout.LayoutParams(dp(112), dp(112)))
    addView(label(item.name, 19f, Colors.TEXT).apply {
        gravity = Gravity.CENTER
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
        setPadding(dp(10), dp(10), dp(10), 0)
    })
    onPress(item.open)
    setOnLongClickListener {
        onHold(item)
        true
    }
}

fun Context.picture(item: Item) = ImageView(this).apply {
    setImageBitmap(item.icon)
    contentDescription = item.name
}

/** Rows of tiles. With no [rowHeight], the rows share the height of the page. */
fun Context.tileRows(items: List<Item>, rows: Int, rowHeight: Int?, onHold: (Item) -> Unit): LinearLayout {
    val page = column()
    for (r in 0 until rows) {
        val row = LinearLayout(this)
        for (c in 0 until COLUMNS) {
            val item = items.getOrNull(r * COLUMNS + c)
            val view = if (item == null) View(this) else tile(item, onHold)
            row.addView(view, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        val size = if (rowHeight == null) LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f) else LinearLayout.LayoutParams(MATCH_PARENT, rowHeight)
        page.addView(row, size)
    }
    return page
}
