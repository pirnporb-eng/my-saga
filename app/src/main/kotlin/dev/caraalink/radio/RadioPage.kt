package dev.caraalink.radio

import android.content.Context
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.R
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.picture
import app.mysaga.looks.rounded
import dev.caraalink.home.change

/** The radio page: what plays now on the left, and a tile for each station on the right. */
class RadioPage(context: Context) : LinearLayout(context) {
    private val logo = ImageView(context)
    private val name = context.label("", 30, Colors.TEXT, Fonts.title)
    private val note = context.label("", 18, Colors.MUTED).apply {
        gravity = Gravity.CENTER
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    private val playIcon = context.picture(R.drawable.ic_play)
    private val lights = mutableMapOf<Station, View>()
    private val pictures = mutableMapOf<Station, ImageView>()
    private var shown: Station? = null
    private var showsPause = false

    init {
        val gap = context.dp(24)
        setPadding(gap, context.dp(72), gap, gap)
        addView(context.column().apply {
            frost(38)
            gravity = Gravity.CENTER_HORIZONTAL
            val edge = context.dp(20)
            setPadding(edge, edge, edge, context.dp(12))
            addView(View(context), LayoutParams(1, 0, 1f))
            addView(logo, LayoutParams(context.dp(180), context.dp(180)))
            addView(name, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(20) })
            addView(note, LayoutParams(MATCH_PARENT, context.dp(48)).apply { topMargin = context.dp(8) })
            addView(View(context), LayoutParams(1, 0, 1f))
            addView(LinearLayout(context).apply {
                addView(control("Previous station", context.picture(R.drawable.ic_previous), 44) { Radio.skip(context, -1) })
                addView(control("Play or pause", playIcon, 62) { if (Radio.isOn) Radio.playOrPause() else Radio.play(context, current()) })
                addView(control("Next station", context.picture(R.drawable.ic_next), 44) { Radio.skip(context, 1) })
            }, LayoutParams(MATCH_PARENT, context.dp(92)))
        }, LayoutParams(0, MATCH_PARENT, 0.8f))

        addView(context.column().apply {
            for (three in STATIONS.chunked(3)) {
                addView(LinearLayout(context).apply {
                    for (station in three) addView(tile(station), LayoutParams(0, MATCH_PARENT, 1f).apply { leftMargin = context.dp(12) })
                }, LayoutParams(MATCH_PARENT, 0, 1f).apply { if (three.first() != STATIONS.first()) topMargin = context.dp(12) })
            }
        }, LayoutParams(0, MATCH_PARENT, 1.2f))
        refresh()
    }

    /** Called every second while the home screen can be seen, and after every tap. */
    fun refresh() {
        StationLogos.load(context) { station ->
            pictures[station]?.setImageDrawable(StationLogos.tile(context, station))
            if (station == shown) logo.setImageDrawable(StationLogos.tile(context, station))
        }
        val now = current()
        if (now != shown) {
            shown = now
            logo.setImageDrawable(StationLogos.tile(context, now))
            name.change(now.name)
        }
        for ((station, light) in lights) light.visibility = if (Radio.isOn && station == Radio.station) VISIBLE else INVISIBLE
        note.change(Radio.words("Live"))
        if (Radio.wantsToPlay != showsPause) {
            showsPause = Radio.wantsToPlay
            playIcon.setImageResource(if (showsPause) R.drawable.ic_pause else R.drawable.ic_play)
        }
    }

    private fun current() = Radio.station ?: STATIONS.first()

    private fun tile(station: Station) = FrameLayout(context).apply {
        frost(26)
        contentDescription = station.name
        val light = View(context).apply { background = context.rounded(Colors.SELECTED, 26) }
        lights[station] = light
        addView(light, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(context.column().apply {
            gravity = Gravity.CENTER
            val picture = ImageView(context).apply { setImageDrawable(StationLogos.tile(context, station)) }
            pictures[station] = picture
            addView(picture, LayoutParams(context.dp(88), context.dp(88)))
            addView(context.label(station.name, 18, Colors.TEXT, Fonts.title), LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(9) })
        }, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        onPress {
            Radio.play(context, station)
            refresh()
        }
    }

    private fun control(words: String, icon: ImageView, size: Int, press: () -> Unit) = FrameLayout(context).apply {
        contentDescription = words
        layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
        addView(icon, FrameLayout.LayoutParams(context.dp(size), context.dp(size), Gravity.CENTER))
        onPress {
            press()
            refresh()
        }
    }
}
