package dev.caraalink.home

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.TextView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.dp
import app.mysaga.looks.label
import app.mysaga.looks.rounded

/** The home screens side by side. The one in use is lit. */
@SuppressLint("ViewConstructor")
class HomeLookPicker(context: Context, private var chosen: HomeLook, choose: (HomeLook) -> Unit) : LinearLayout(context) {
    private val names: Map<HomeLook, TextView> = HomeLook.entries.associateWith { look ->
        context.label(look.title, 20, Colors.TEXT, Fonts.title).apply {
            gravity = Gravity.CENTER
            contentDescription = "${look.title} home screen"
            setOnClickListener {
                chosen = look
                show()
                choose(look)
            }
        }
    }

    init {
        background = context.rounded(Colors.LINE, 25)
        val edge = context.dp(4)
        setPadding(edge, edge, edge, edge)
        layoutParams = LayoutParams(context.dp(220), context.dp(52))
        names.values.forEach { addView(it, LayoutParams(0, MATCH_PARENT, 1f)) }
        show()
    }

    private fun show() = names.forEach { (look, name) -> name.background = if (look == chosen) context.rounded(Colors.SELECTED, 22) else null }
}
