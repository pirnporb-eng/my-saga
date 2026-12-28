package dev.caraalink.home

import android.content.Context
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
import app.mysaga.looks.arrive
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.picture
import dev.caraalink.drive.DrivePage
import dev.caraalink.drive.TripMeter
import dev.caraalink.video.AaCarView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The first page: Android Auto live in a big window, and the clock, the music and the speed beside it. */
class CarHomePage(
    context: Context,
    private val music: PhoneMusic,
    openAuto: () -> Unit,
    openMusic: () -> Unit,
    openDrive: () -> Unit,
    openRadio: () -> Unit,
) : FrameLayout(context) {
    private val clock = ClockView(context, 88)
    private val date = context.label("", 19, Colors.TEXT, Fonts.title)
    private val songName = context.label("Music", 20, Colors.TEXT, Fonts.title).lines(2)
    private val songArtist = context.label("", 17, Colors.MUTED).lines(1)
    private val playerLogo = context.picture(R.drawable.tile_music)
    private var shownPlayer: String? = null
    private val playIcon = context.picture(R.drawable.ic_play)
    private val speed = context.label("", 80, Colors.TEXT, Fonts.clock)
    private val speedNote = context.label("", 17, Colors.MUTED)
    private var showsPause = false

    private val live = LiveWindow(context, openAuto)
    private val time = context.column().apply {
        setPadding(context.dp(6), 0, 0, 0)
        addView(clock)
        addView(date, below(6))
    }
    private val musicCard = card().apply {
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(playerLogo, LinearLayout.LayoutParams(context.dp(64), context.dp(64)))
            addView(context.column().apply {
                addView(songName)
                addView(songArtist, below(5))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = context.dp(14) })
        })
        addView(space())
        addView(LinearLayout(context).apply {
            addView(control("Previous song", context.picture(R.drawable.ic_previous), 38, music::previous))
            addView(control("Play or pause", playIcon, 54, music::playOrPause))
            addView(control("Next song", context.picture(R.drawable.ic_next), 38, music::next))
        }, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(76)))
        onPress { if (music.isRadio) openRadio() else openMusic() }
    }
    private val driveCard = LinearLayout(context).apply {
        frost(34)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(20), 0, context.dp(20), 0)
        addView(speed, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(context.column().apply {
            addView(context.label("km/h", 22, Colors.TEXT, Fonts.title), below(0))
            addView(speedNote, below(5))
        })
        onPress(openDrive)
    }

    init {
        val gap = context.dp(24)
        setPadding(gap, context.dp(72), gap, gap) // the signal and the battery are above it
        clipChildren = false
        clipToPadding = false
        val side = context.column().apply {
            clipChildren = false
            addView(time, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(musicCard, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1.4f).apply { topMargin = context.dp(18) })
            addView(driveCard, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = context.dp(16) })
        }
        addView(LinearLayout(context).apply {
            clipChildren = false
            addView(live, LinearLayout.LayoutParams(0, MATCH_PARENT, 1.75f))
            addView(side, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { leftMargin = context.dp(16) })
        }, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        refresh()
    }

    fun arrive() = listOf(live, time, musicCard, driveCard).forEachIndexed { i, view -> view.arrive(i) }

    fun showAuto(state: String) = live.say(state)

    fun showLive(auto: AaCarView?) = live.show(auto)

    /** Called every second while the page can be seen. Only what changed is drawn again. */
    fun refresh() {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        clock.show(SimpleDateFormat(pattern, Locale.ENGLISH).format(now))
        date.change(SimpleDateFormat("EEE, d MMMM", Locale.ENGLISH).format(now))

        val song = music.song()
        val playing = song?.playing ?: music.somethingPlays
        songName.change(song?.title ?: "Music")
        songArtist.change(song?.artist ?: if (playing) "Playing" else "Not playing")
        showPlayer(song?.player)
        if (playing != showsPause) {
            showsPause = playing
            playIcon.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        }

        val kmh = GpsSpeed.kmh()
        speed.change(kmh?.toString() ?: "--")
        speedNote.change(if (kmh == null) "Waiting for GPS" else "Trip A " + DrivePage.km(TripMeter.trips(context).a))
    }

    /** The logo of the app that plays, on the same white tile as other apps. A radio station's logo fills the tile, and without a logo it is My Saga's own music icon. */
    private fun showPlayer(player: String?) {
        val logo = player?.let(music::logoOf)
        val now = if (logo == null) null else player // a station's logo can come later, so then it is asked again
        if (now == shownPlayer) return
        shownPlayer = now
        val onTile = logo != null && !music.isRadio
        val edge = if (onTile) context.dp(10) else 0
        playerLogo.setPadding(edge, edge, edge, edge)
        if (onTile) playerLogo.setBackgroundResource(R.drawable.plate) else playerLogo.background = null
        if (logo == null) playerLogo.setImageResource(R.drawable.tile_music) else playerLogo.setImageDrawable(logo)
    }

    private fun android.widget.TextView.lines(most: Int) = apply {
        maxLines = most
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun card() = context.column().apply {
        frost(34)
        val edge = context.dp(18)
        setPadding(edge, edge, edge, context.dp(10))
    }

    /** Pushes what follows to the bottom. */
    private fun space() = View(context).apply { layoutParams = LinearLayout.LayoutParams(1, 0, 1f) }

    private fun below(gap: Int) = LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(gap) }

    private fun control(name: String, icon: ImageView, size: Int, press: () -> Unit) = FrameLayout(context).apply {
        contentDescription = name
        layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
        addView(icon, FrameLayout.LayoutParams(context.dp(size), context.dp(size), Gravity.CENTER))
        onPress(press)
    }
}

/** Setting the same words again would draw the page again for nothing. */
internal fun android.widget.TextView.change(words: String) {
    if (text.toString() != words) text = words
}
