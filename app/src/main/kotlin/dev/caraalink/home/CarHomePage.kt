package dev.caraalink.home

import android.content.Context
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mysaga.looks.ClockView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.R
import app.mysaga.looks.arrive
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.picture
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The first page: the date and time, and three glass widgets for Android Auto, music and the drive. */
class CarHomePage(context: Context, private val music: PhoneMusic, openAuto: () -> Unit) : LinearLayout(context) {
    private val clock = ClockView(context)
    private val date = context.label("", 25, Colors.TEXT, Fonts.title)
    private val autoState = context.label("", 18, Colors.MUTED)
    private val musicState = context.label("", 18, Colors.MUTED)
    private val playIcon = context.picture(R.drawable.ic_play)
    private val speed = context.label("", 92, Colors.TEXT, Fonts.clock)
    private val speedNote = context.label("", 18, Colors.MUTED)
    private val battery = context.label("", 18, Colors.TEXT)
    private var showsPause = false

    private val top = context.column().apply {
        gravity = Gravity.CENTER
        addView(date, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = context.dp(14) })
        addView(clock, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }
    private val autoWidget = widget().apply {
        addView(context.picture(R.drawable.tile_auto), LayoutParams(context.dp(80), context.dp(80)))
        addView(space())
        addView(context.label("Android Auto", 28, Colors.TEXT, Fonts.title))
        addView(autoState, below(8))
        onPress(openAuto)
    }
    private val musicWidget = widget().apply {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(context.picture(R.drawable.tile_music), LayoutParams(context.dp(80), context.dp(80)))
            addView(context.column().apply {
                addView(context.label("Music", 23, Colors.TEXT, Fonts.title))
                addView(musicState, below(6))
            }, LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = context.dp(16) })
        })
        addView(space())
        addView(LinearLayout(context).apply {
            addView(control("Previous song", context.picture(R.drawable.ic_previous), 44, music::previous))
            addView(control("Play or pause", playIcon, 62, music::playOrPause))
            addView(control("Next song", context.picture(R.drawable.ic_next), 44, music::next))
        }, LayoutParams(MATCH_PARENT, context.dp(92)))
    }
    private val driveWidget = widget().apply {
        addView(speed)
        addView(speedNote, below(2))
        addView(space())
        addView(context.label("Phone battery", 18, Colors.MUTED))
        addView(battery, below(6))
    }

    init {
        orientation = VERTICAL
        val gap = context.dp(24)
        setPadding(gap, gap, gap, gap)
        addView(top, LayoutParams(MATCH_PARENT, 0, 1f))
        val row = LinearLayout(context)
        row.addView(autoWidget, LayoutParams(0, MATCH_PARENT, 1f))
        row.addView(musicWidget, LayoutParams(0, MATCH_PARENT, 1.12f).apply { setMargins(context.dp(18), 0, context.dp(18), 0) })
        row.addView(driveWidget, LayoutParams(0, MATCH_PARENT, 0.9f))
        addView(row, LayoutParams(MATCH_PARENT, context.dp(270)))
        refresh()
    }

    fun arrive() = listOf(top, autoWidget, musicWidget, driveWidget).forEachIndexed { i, view -> view.arrive(i) }

    fun showAuto(state: String) = autoState.change(state)

    /** Called every second while the page can be seen. Only what changed is drawn again. */
    fun refresh() {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        clock.show(SimpleDateFormat(pattern, Locale.ENGLISH).format(now))
        date.change(SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now))

        val playing = music.playing
        musicState.change(if (playing) "Playing" else "Not playing")
        if (playing != showsPause) {
            showsPause = playing
            playIcon.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        }

        val kmh = GpsSpeed.kmh()
        speed.change(kmh?.toString() ?: "--")
        speedNote.change(if (kmh == null) "Waiting for GPS" else "km/h by GPS")
        battery.change(batteryLine(context))
    }

    private fun widget() = context.column().apply {
        frost(38)
        val edge = context.dp(22)
        setPadding(edge, edge, edge, edge)
    }

    /** Pushes what follows to the bottom. */
    private fun space() = View(context).apply { layoutParams = LayoutParams(1, 0, 1f) }

    private fun below(gap: Int) = LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(gap) }

    private fun control(name: String, icon: ImageView, size: Int, press: () -> Unit) = FrameLayout(context).apply {
        contentDescription = name
        layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
        addView(icon, FrameLayout.LayoutParams(context.dp(size), context.dp(size), Gravity.CENTER))
        onPress(press)
    }
}

/** Setting the same words again would draw the page again for nothing. */
internal fun android.widget.TextView.change(words: String) {
    if (text.toString() != words) text = words
}
