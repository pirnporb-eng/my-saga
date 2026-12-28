package app.mysaga.player

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout

/** The row at the bottom. It stays there on every screen of My Saga. */
class ShortcutBar(context: Context, private val onHold: (Item) -> Unit) : LinearLayout(context) {
    private var shown = emptyList<Item>()

    init {
        gravity = Gravity.CENTER
        setBackgroundColor(Colors.BAR)
    }

    fun show(items: List<Item>) {
        if (items.map { it.id } == shown.map { it.id }) return
        shown = items
        removeAllViews()
        for (item in items) {
            val button = FrameLayout(context)
            val size = context.dp(60)
            button.addView(context.picture(item), FrameLayout.LayoutParams(size, size, Gravity.CENTER))
            button.onPress(item.open)
            button.setOnLongClickListener {
                onHold(item)
                true
            }
            addView(button, LayoutParams(context.dp(120), MATCH_PARENT))
        }
    }
}
