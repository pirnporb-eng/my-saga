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

/** The first page: the date and time, and a stage with Android Auto live in front, music on the left and the speed on the right. */
class CarHomePage(
    context: Context,
    private val music: PhoneMusic,
    openAuto: () -> Unit,
    openMusic: () -> Unit,
    openDrive: () -> Unit,
) : LinearLayout(context) {
    private val clock = ClockView(context, 92)
    private val date = context.label("", 23, Colors.TEXT, Fonts.title)
    private val songName = context.label("Music", 21, Colors.TEXT, Fonts.title).lines(2)
    private val songArtist = context.label("", 18, Colors.MUTED).lines(1)
    private val playerLogo = context.picture(R.drawable.tile_music)
    private var shownPlayer: String? = null
    private val playIcon = context.picture(R.drawable.ic_play)
    private val speed = context.label("", 88, Colors.TEXT, Fonts.clock)
    private val speedNote = context.label("", 18, Colors.MUTED)
    private var showsPause = false

    private val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(clock)
        addView(date, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = context.dp(18) })
    }
    private val live = LiveWindow(context, openAuto)
    private val musicCard = card(leftSide = true).apply {
        addView(playerLogo, LayoutParams(context.dp(76), context.dp(76)))
        addView(songName, below(16))
        addView(songArtist, below(6))
        addView(space())
        addView(LinearLayout(context).apply {
            addView(control("Previous song", context.picture(R.drawable.ic_previous), 32, music::previous))
            addView(control("Play or pause", playIcon, 46, music::playOrPause))
            addView(control("Next song", context.picture(R.drawable.ic_next), 32, music::next))
        }, LayoutParams(MATCH_PARENT, context.dp(84)))
        onPress(openMusic)
    }
    private val driveCard = card(leftSide = false).apply {
        gravity = Gravity.END
        addView(speed, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(context.label("km/h", 24, Colors.TEXT, Fonts.title), below(4))
        addView(space())
        addView(speedNote.apply { gravity = Gravity.END })
        onPress(openDrive)
    }
    private val stage = Stage(context, musicCard, live, driveCard)

    init {
        orientation = VERTICAL
        val gap = context.dp(24)
        setPadding(gap, gap, gap, gap)
        clipChildren = false
        clipToPadding = false
        addView(header, LayoutParams(MATCH_PARENT, context.dp(92)))
        addView(stage, LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = context.dp(10) })
        refresh()
    }

    fun arrive() = listOf(header, live, musicCard, driveCard).forEachIndexed { i, view -> view.arrive(i) }

    fun showAuto(state: String) = live.say(state)

    fun showLive(auto: AaCarView?) = live.show(auto)

    /** Called every second while the page can be seen. Only what changed is drawn again. */
    fun refresh() {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        clock.show(SimpleDateFormat(pattern, Locale.ENGLISH).format(now))
        date.change(SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now))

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
        speedNote.change(if (kmh == null) "Waiting\nfor GPS" else "Trip A\n" + DrivePage.km(TripMeter.trips(context).a))
    }

    /** The logo of the app that plays, on the same white tile as other apps, or My Saga's own music icon. */
    private fun showPlayer(player: String?) {
        if (player == shownPlayer) return
        shownPlayer = player
        val logo = player?.let(music::logoOf)
        val edge = if (logo == null) 0 else context.dp(12)
        playerLogo.setPadding(edge, edge, edge, edge)
        if (logo == null) {
            playerLogo.background = null
            playerLogo.setImageResource(R.drawable.tile_music)
        } else {
            playerLogo.setBackgroundResource(R.drawable.plate)
            playerLogo.setImageDrawable(logo)
        }
    }

    private fun android.widget.TextView.lines(most: Int) = apply {
        maxLines = most
        ellipsize = TextUtils.TruncateAt.END
    }

    /** The inner side lies under the live window, so it keeps more room there. */
    private fun card(leftSide: Boolean) = context.column().apply {
        frost(34)
        val edge = context.dp(18)
        val under = context.dp(Stage.UNDER + 10)
        setPadding(if (leftSide) edge else under, edge, if (leftSide) under else edge, edge)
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
