package app.mysaga.player

import android.content.Context
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.TextView

/** The home pages, with an arrow at each side and dots below. */
class HomeView(context: Context, private val onHold: (Item) -> Unit) : FrameLayout(context) {
    val pager = Pager(context)
    private val dots = PageDots(context)
    private val back = arrow("\u2039", -1)
    private val next = arrow("\u203A", 1)
    private var shown = emptyList<Item>()

    init {
        val side = context.dp(52)
        addView(pager, LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { setMargins(side, 0, side, context.dp(22)) })
        addView(dots, LayoutParams(MATCH_PARENT, context.dp(22), Gravity.BOTTOM))
        addView(back, LayoutParams(side, MATCH_PARENT, Gravity.START))
        addView(next, LayoutParams(side, MATCH_PARENT, Gravity.END))
        pager.onMove = ::moved
    }

    fun show(items: List<Item>) {
        if (items.map { it.id } == shown.map { it.id }) return
        val known = shown.map { it.id }
        shown = items
        val pages = items.chunked(Layout.TILES_PER_PAGE).map { context.tileRows(it, rows = 2, rowHeight = null, onHold = onHold) }
        pager.setPages(pages)
        dots.count = pages.size
        moved(pager.page.toFloat())
        // Only tiles that were not there yet slide in.
        val first = pages.firstOrNull() ?: return
        items.take(Layout.TILES_PER_PAGE).forEachIndexed { i, item ->
            if (item.id !in known) (first.getChildAt(i / COLUMNS) as ViewGroup).getChildAt(i % COLUMNS).arrive(i % COLUMNS + i / COLUMNS)
        }
    }

    private fun moved(position: Float) {
        dots.position = position
        back.alpha = position.coerceIn(0f, 1f)
        next.alpha = (dots.count - 1 - position).coerceIn(0f, 1f)
    }

    private fun arrow(sign: String, step: Int): TextView = context.label(sign, 44f, Colors.MUTED, "sans-serif-light").apply {
        gravity = Gravity.CENTER
        onPress { pager.goTo(pager.page + step) }
    }
}
