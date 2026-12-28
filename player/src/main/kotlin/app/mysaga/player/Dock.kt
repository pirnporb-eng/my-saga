package app.mysaga.player

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout

/** One button of the dock. [page] is the page it stands for, or null when it opens something else. */
class DockButton(val name: String, val picture: Int, val page: Int?, val hold: (() -> Unit)? = null, val press: () -> Unit)

/** The glass bar at the side. A soft light glides to the button of the page that is shown. */
class Dock(context: Context, private val buttons: List<DockButton>) : FrameLayout(context) {
    private val lightSize = context.dp(76)
    private val light = View(context).apply { background = context.rounded(Colors.SELECTED, 24) }
    private var position = 0f

    /** The button of each page, in the order of the pages. */
    private val pageButtons = buttons.indices.filter { buttons[it].page != null }.sortedBy { buttons[it].page }

    init {
        frost(36)
        setPadding(0, context.dp(6), 0, context.dp(6))
        addView(light, LayoutParams(lightSize, lightSize, Gravity.CENTER_HORIZONTAL))
        val column = context.column()
        for (button in buttons) {
            val place = FrameLayout(context).apply {
                contentDescription = button.name
                addView(context.picture(button.picture), LayoutParams(context.dp(60), context.dp(60), Gravity.CENTER))
                onPress(button.press)
                button.hold?.let { hold -> setOnLongClickListener { hold(); true } }
            }
            column.addView(place, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        addView(column, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun moveTo(newPosition: Float) {
        position = newPosition
        // Between two pages, the light is just as far between their buttons.
        val from = newPosition.toInt().coerceIn(0, pageButtons.size - 2)
        val button = pageButtons[from] + (newPosition - from) * (pageButtons[from + 1] - pageButtons[from])
        val step = (height - paddingTop - paddingBottom).toFloat() / buttons.size
        light.translationY = (button + 0.5f) * step - lightSize / 2f
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        moveTo(position)
    }
}
