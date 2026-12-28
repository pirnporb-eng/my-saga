package dev.caraalink.home

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mysaga.looks.Colors
import app.mysaga.looks.Theme
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.rounded

/** The themes as small pictures in a row, with a white ring around the one in use. */
class ThemePicker(context: Context, choose: (Theme) -> Unit) : LinearLayout(context) {
    private val rings = Theme.entries.associateWith { View(context).apply { background = ring() } }

    init {
        for (theme in Theme.entries) {
            val picture = FrameLayout(context).apply {
                addView(smallPicture(theme), inside(5))
                addView(rings.getValue(theme), inside(0))
            }
            addView(context.column().apply {
                contentDescription = "${theme.title} theme"
                gravity = Gravity.CENTER_HORIZONTAL
                addView(picture, LayoutParams(MATCH_PARENT, context.dp(80)))
                addView(context.label(theme.title, 17, Colors.TEXT), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(6) })
                onPress { choose(theme) }
            }, LayoutParams(0, WRAP_CONTENT, 1f))
        }
        refresh()
    }

    fun refresh() = rings.forEach { (theme, ring) -> ring.visibility = if (theme == Theme.current) VISIBLE else INVISIBLE }

    private fun smallPicture(theme: Theme) = ImageView(context).apply {
        val quarter = BitmapFactory.Options().apply { inSampleSize = 4 }
        setImageBitmap(BitmapFactory.decodeResource(resources, theme.wallpaper, quarter))
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = context.rounded(Colors.LINE, 14)
        clipToOutline = true
    }

    private fun ring() = GradientDrawable().apply {
        cornerRadius = context.dp(18).toFloat()
        setStroke(context.dp(3), Colors.TEXT)
    }

    private fun inside(edge: Int) = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
        val gap = context.dp(edge)
        setMargins(gap, gap, gap, gap)
    }
}
