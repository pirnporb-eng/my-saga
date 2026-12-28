package app.mysaga.player

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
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
import app.mysaga.looks.appIcon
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

/** The first page: the date and time, and three glass widgets for Android Auto, music and apps. */
class HomePage(
    context: Context,
    private val music: Music,
    openAuto: () -> Unit,
    openMusic: () -> Unit,
    openApps: () -> Unit,
) : LinearLayout(context) {
    private val clock = ClockView(context)
    private val date = context.label("", 25, Colors.TEXT, Fonts.title)
    private val song = line("Music", 23, Colors.TEXT, Fonts.title)
    private val artist = line("Nothing playing", 18, Colors.MUTED, Fonts.text)
    private val playIcon = context.picture(R.drawable.ic_play)
    private val folder = context.column()

    private val top = context.column().apply {
        gravity = Gravity.CENTER
        addView(date, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { bottomMargin = context.dp(14) })
        addView(clock, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
    }
    private val autoWidget = widget(openAuto).apply {
        addView(context.picture(R.drawable.tile_auto), LayoutParams(context.dp(80), context.dp(80)))
        addView(View(context), LayoutParams(1, 0, 1f)) // pushes the words to the bottom
        addView(context.label("Android Auto", 28, Colors.TEXT, Fonts.title))
        addView(context.label("Not ready yet.\nTap to check this player.", 18, Colors.MUTED).apply {
            setPadding(0, context.dp(8), 0, 0)
            setLineSpacing(context.dp(4).toFloat(), 1f)
        })
    }
    private val musicWidget = widget(openMusic).apply {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(context.picture(R.drawable.tile_music), LayoutParams(context.dp(80), context.dp(80)))
            addView(context.column().apply {
                addView(song)
                addView(artist.apply { setPadding(0, context.dp(6), 0, 0) })
            }, LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = context.dp(16) })
        })
        addView(View(context), LayoutParams(1, 0, 1f))
        addView(LinearLayout(context).apply {
            addView(control("Previous song", context.picture(R.drawable.ic_previous), 44, music::previous))
            addView(control("Play or pause", playIcon, 62, music::playOrPause))
            addView(control("Next song", context.picture(R.drawable.ic_next), 44, music::next))
        }, LayoutParams(MATCH_PARENT, context.dp(92)))
    }
    private val appsWidget = widget(openApps).apply {
        contentDescription = "All apps"
        addView(folder, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    init {
        orientation = VERTICAL
        val gap = context.dp(24)
        setPadding(gap, gap, gap, gap)
        addView(top, LayoutParams(MATCH_PARENT, 0, 1f))
        val row = LinearLayout(context)
        row.addView(autoWidget, LayoutParams(0, MATCH_PARENT, 1f))
        row.addView(musicWidget, LayoutParams(0, MATCH_PARENT, 1.12f).apply { setMargins(context.dp(18), 0, context.dp(18), 0) })
        row.addView(appsWidget, LayoutParams(context.dp(270), MATCH_PARENT))
        addView(row, LayoutParams(MATCH_PARENT, context.dp(270)))
        music.onChange = ::showMusic
        refresh()
    }

    fun arrive() = listOf(top, autoWidget, musicWidget, appsWidget).forEachIndexed { i, view -> view.arrive(i) }

    fun refresh() {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        clock.show(SimpleDateFormat(pattern, Locale.ENGLISH).format(now))
        date.text = SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now)
    }

    /** The apps widget is a folder with the first nine icons. */
    fun showApps(apps: List<App>) {
        folder.removeAllViews()
        for (r in 0 until 3) {
            val row = LinearLayout(context)
            for (c in 0 until 3) {
                val place = FrameLayout(context)
                apps.getOrNull(r * 3 + c)?.let { app ->
                    place.addView(context.appIcon(app.icon, 62), FrameLayout.LayoutParams(context.dp(62), context.dp(62), Gravity.CENTER))
                }
                row.addView(place, LayoutParams(0, MATCH_PARENT, 1f))
            }
            folder.addView(row, LayoutParams(MATCH_PARENT, 0, 1f))
        }
    }

    private fun showMusic() {
        song.text = music.song.ifEmpty { "Music" }
        artist.text = music.artist
        playIcon.setImageResource(if (music.playing) R.drawable.ic_pause else R.drawable.ic_play)
    }

    private fun widget(open: () -> Unit) = context.column().apply {
        frost(38)
        val edge = context.dp(22)
        setPadding(edge, edge, edge, edge)
        onPress(open)
    }

    private fun control(name: String, icon: ImageView, size: Int, press: () -> Unit) = FrameLayout(context).apply {
        contentDescription = name
        layoutParams = LayoutParams(0, MATCH_PARENT, 1f)
        addView(icon, FrameLayout.LayoutParams(context.dp(size), context.dp(size), Gravity.CENTER))
        onPress(press)
    }

    private fun line(value: String, size: Int, color: Int, font: Typeface) = context.label(value, size, color, font).apply {
        setSingleLine()
        ellipsize = TextUtils.TruncateAt.END
    }
}
