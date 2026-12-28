package app.mysaga.player

import android.content.Context
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout

/** Shows one panel over the home pages. It rises into place, and sinks away when it closes. */
class PanelHost(context: Context, private val home: View) : FrameLayout(context) {
    var open: View? = null
        private set

    init {
        addView(home, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    fun show(panel: View) {
        val before = open
        if (panel === before) return
        open = panel
        panel.animate().cancel()
        if (panel.parent == null) {
            panel.setBackgroundColor(Colors.BLACK)
            panel.alpha = 0f
            panel.translationY = height * 0.12f
            addView(panel, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        panel.bringToFront()
        // What is behind a panel that fills the place doesn't have to be drawn.
        move(panel, alpha = 1f, y = 0f) {
            if (open === panel) {
                home.visibility = View.INVISIBLE
                before?.let(::removeView)
            }
        }
    }

    fun close() {
        val panel = open ?: return
        open = null
        home.visibility = View.VISIBLE
        move(panel, alpha = 0f, y = height * 0.12f) { if (open !== panel) removeView(panel) }
    }

    private fun move(panel: View, alpha: Float, y: Float, after: () -> Unit) {
        panel.animate().alpha(alpha).translationY(y)
            .setDuration(280).setInterpolator(DecelerateInterpolator(2f))
            .withLayer().withEndAction(after).start()
    }
}
