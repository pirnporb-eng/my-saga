package dev.caraalink.home

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import app.mysaga.looks.dp

/** Three cards like on a stage: a big one in front, and one on each side, turned a little towards it. */
@SuppressLint("ViewConstructor")
class Stage(context: Context, leftCard: View, private val front: View, rightCard: View) : ViewGroup(context) {
    private val left = soft(leftCard)
    private val right = soft(rightCard)
    private val spread = context.dp(44)
    private val glow = Glow(context, spread)

    init {
        clipChildren = false
        addView(left)
        addView(right)
        addView(glow)
        addView(front)
        for ((side, angle) in listOf(left to TURN, right to -TURN)) {
            side.rotationY = angle
            side.cameraDistance = resources.displayMetrics.density * 1280 * 2.2f
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val width = MeasureSpec.getSize(widthSpec)
        val height = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(width, height)
        val screen = resources.displayMetrics
        val (frontWidth, frontHeight) = frontSize(width, height, context.dp(SIDE), screen.widthPixels / screen.heightPixels.toFloat())
        front.measure(exactly(frontWidth), exactly(frontHeight))
        glow.measure(exactly(frontWidth + 2 * spread), exactly(frontHeight + 2 * spread))
        // The sides reach a little under the front card, but their contents stay in what can be seen.
        val sideWidth = (width - frontWidth) / 2 + context.dp(UNDER)
        val sideHeight = frontHeight - context.dp(44)
        left.measure(exactly(sideWidth), exactly(sideHeight))
        right.measure(exactly(sideWidth), exactly(sideHeight))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        val height = b - t
        middle(front, width / 2, height / 2)
        middle(glow, width / 2, height / 2)
        middle(left, left.measuredWidth / 2, height / 2)
        middle(right, width - right.measuredWidth / 2, height / 2)
        left.pivotX = 0f
        left.pivotY = left.height / 2f
        right.pivotX = right.width.toFloat()
        right.pivotY = right.height / 2f
    }

    /** A tilted edge looks like a staircase. As one picture with an empty rim, the graphics chip smooths it. */
    private fun soft(card: View) = FrameLayout(context).apply {
        val rim = context.dp(3)
        setPadding(rim, rim, rim, rim)
        clipToPadding = false
        setLayerType(LAYER_TYPE_HARDWARE, null)
        addView(card)
    }

    private fun middle(view: View, x: Int, y: Int) {
        val left = x - view.measuredWidth / 2
        val top = y - view.measuredHeight / 2
        view.layout(left, top, left + view.measuredWidth, top + view.measuredHeight)
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    companion object {
        private const val TURN = 16f
        private const val SIDE = 156
        const val UNDER = 26

        /** As big as fits between the sides. It may be up to a fifth taller than the car's screen shape, which cuts the picture's sides. */
        internal fun frontSize(width: Int, height: Int, side: Int, screenShape: Float): Pair<Int, Int> {
            val widest = width - 2 * side
            val tall = minOf(height, (widest / screenShape * 1.2f).toInt())
            return minOf(widest, (tall * screenShape).toInt()) to tall
        }
    }
}
