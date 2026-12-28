package app.mysaga.player

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout

/** The page names. The pill behind them moves together with the pages. */
class BottomBar(context: Context, names: List<String>, onChoose: (Int) -> Unit) : FrameLayout(context) {
    private val pill = View(context).apply { background = context.rounded(Colors.PILL, 26) }
    private val itemWidth = context.dp(170)

    init {
        val strip = FrameLayout(context)
        strip.addView(pill, LayoutParams(itemWidth, MATCH_PARENT))
        val row = LinearLayout(context)
        names.forEachIndexed { page, name ->
            row.addView(context.label(name, 20f, Colors.TEXT).apply {
                gravity = Gravity.CENTER
                onPress { onChoose(page) }
            }, LinearLayout.LayoutParams(itemWidth, MATCH_PARENT))
        }
        strip.addView(row)
        addView(strip, LayoutParams(itemWidth * names.size, context.dp(52), Gravity.CENTER))
    }

    fun moveTo(position: Float) {
        pill.translationX = position * itemWidth
    }
}
