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
import dev.caraalink.weather.Weather
import dev.caraalink.weather.WeatherNow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The first page: Android Auto, the clock, the weather, the music and the speed, arranged as [look] says. */
class CarHomePage(
    context: Context,
    private val look: HomeLook,
    private val music: PhoneMusic,
    openAuto: () -> Unit,
    openMusic: () -> Unit,
    openDrive: () -> Unit,
    openRadio: () -> Unit,
) : FrameLayout(context) {
    private val cards = look == HomeLook.CARDS
    private val clock = ClockView(context, if (cards) 148 else 76)
    private val date = context.label("", if (cards) 27 else 19, Colors.TEXT, Fonts.title)

    private val songName = context.label("Music", 20, Colors.TEXT, Fonts.title).lines(2)
    private val songArtist = context.label("", 17, Colors.MUTED).lines(1)
    private val songHint = context.label("", 17, Colors.MUTED)
    private val playerLogo = context.picture(R.drawable.tile_music)
    private var shownPlayer: String? = null
    private val playIcon = context.picture(R.drawable.ic_play)
    private var showsPause = false

    private val speed = context.label("", if (cards) 100 else 80, Colors.TEXT, Fonts.clock)
    private val speedNote = context.label("", 17, Colors.MUTED)

    private val sky = context.picture(R.drawable.weather_cloud)
    private val degrees = context.label("", if (cards) 54 else 25, Colors.TEXT, Fonts.title)
    private val skyName = context.label("", 21, Colors.TEXT, Fonts.title)
    private val rain = context.label("", 17, Colors.MUTED)
    private var shownWeather: Weather? = null

    private val live = LiveWindow(context, openAuto)
    private val autoState = context.label("", 18, Colors.MUTED)

    private val weather = if (cards) weatherCard() else smallWeather()
    private val musicCard = musicCard { if (music.isRadio) openRadio() else openMusic() }
    private val driveCard = if (cards) tallDriveCard(openDrive) else driveCard(openDrive)
    private val autoCard = autoCard(openAuto)
    private val time = context.column()

    init {
        clipChildren = false
        clipToPadding = false
        weather.visibility = INVISIBLE // until it is known
        if (cards) arrangeCards() else arrangeMap()
        refresh()
    }

    private fun arrangeMap() {
        val gap = context.dp(24)
        setPadding(gap, context.dp(72), gap, gap) // the signal and the battery are above it
        time.apply {
            setPadding(context.dp(6), 0, 0, 0)
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(clock)
                addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
                addView(weather)
            })
            addView(date, below(6))
        }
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
    }

    private fun arrangeCards() {
        val gap = context.dp(24)
        setPadding(gap, context.dp(72), gap, gap)
        time.apply {
            addView(date)
            addView(clock)
        }
        addView(context.column().apply {
            clipChildren = false
            addView(LinearLayout(context).apply {
                clipChildren = false
                gravity = Gravity.CENTER_VERTICAL
                setPadding(context.dp(6), 0, context.dp(6), 0)
                addView(time, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                addView(weather, LinearLayout.LayoutParams(context.dp(260), WRAP_CONTENT))
            }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(LinearLayout(context).apply {
                clipChildren = false
                addView(autoCard, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
                addView(musicCard, LinearLayout.LayoutParams(0, MATCH_PARENT, 1.2f).apply { leftMargin = context.dp(18) })
                addView(driveCard, LinearLayout.LayoutParams(0, MATCH_PARENT, 0.85f).apply { leftMargin = context.dp(18) })
            }, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(268)))
        }, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    private fun autoCard(open: () -> Unit) = card().apply {
        addView(context.picture(R.drawable.tile_auto), LinearLayout.LayoutParams(context.dp(76), context.dp(76)))
        addView(space())
        addView(context.label("Android Auto", 25, Colors.TEXT, Fonts.title))
        addView(autoState, below(4))
        addView(View(context), LinearLayout.LayoutParams(1, context.dp(8)))
        onPress(open)
    }

    private fun musicCard(open: () -> Unit) = card().apply {
        val logo = context.dp(if (cards) 76 else 64)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(playerLogo, LinearLayout.LayoutParams(logo, logo))
            addView(context.column().apply {
                addView(songName)
                addView(songArtist, below(5))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { leftMargin = context.dp(14) })
        })
        addView(space())
        if (cards) addView(songHint, below(0).apply { gravity = Gravity.CENTER_HORIZONTAL })
        addView(LinearLayout(context).apply {
            addView(control("Previous song", context.picture(R.drawable.ic_previous), 38, music::previous))
            addView(control("Play or pause", playIcon, 54, music::playOrPause))
            addView(control("Next song", context.picture(R.drawable.ic_next), 38, music::next))
        }, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(76)))
        onPress(open)
    }

    private fun driveCard(open: () -> Unit) = LinearLayout(context).apply {
        frost(34)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(20), 0, context.dp(20), 0)
        addView(speed, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        addView(context.column().apply {
            addView(context.label("km/h", 22, Colors.TEXT, Fonts.title), below(0))
            addView(speedNote, below(5))
        })
        onPress(open)
    }

    private fun tallDriveCard(open: () -> Unit) = card().apply {
        addView(speed)
        addView(space())
        addView(context.label("km/h", 25, Colors.TEXT, Fonts.title))
        addView(speedNote, below(4))
        addView(View(context), LinearLayout.LayoutParams(1, context.dp(8)))
        onPress(open)
    }

    private fun smallWeather() = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(sky, LinearLayout.LayoutParams(context.dp(32), context.dp(32)))
        addView(degrees, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = context.dp(7) })
    }

    private fun weatherCard() = context.column().apply {
        frost(34)
        val edge = context.dp(20)
        setPadding(context.dp(24), edge, context.dp(16), edge)
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(sky, LinearLayout.LayoutParams(context.dp(58), context.dp(58)))
            addView(degrees, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { leftMargin = context.dp(16) })
        })
        addView(skyName, below(10))
        addView(rain, below(5))
    }

    fun arrive() = (if (cards) listOf(time, weather, autoCard, musicCard, driveCard) else listOf(live, time, musicCard, driveCard))
        .forEachIndexed { i, view -> view.arrive(i) }

    fun showAuto(state: String) {
        live.say(state)
        autoState.change(state)
    }

    fun showLive(auto: AaCarView?) {
        if (!cards) live.show(auto)
    }

    /** Called every second while the page can be seen. Only what changed is drawn again. */
    fun refresh() {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        clock.show(SimpleDateFormat(pattern, Locale.ENGLISH).format(now))
        date.change(SimpleDateFormat(if (cards) "EEEE, d MMMM" else "EEE, d MMMM", Locale.ENGLISH).format(now))

        val song = music.song()
        val playing = song?.playing ?: music.somethingPlays
        songName.change(song?.title ?: "Music")
        songArtist.change(song?.artist ?: if (playing) "Playing" else "Not playing")
        songHint.change(if (music.isRadio) "Tap here to open the radio" else "Tap here to open the player")
        showPlayer(song?.player)
        if (playing != showsPause) {
            showsPause = playing
            playIcon.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
        }

        val kmh = GpsSpeed.kmh()
        speed.change(kmh?.toString() ?: "--")
        speedNote.change(if (kmh == null) "Waiting for GPS" else "Trip A " + DrivePage.km(TripMeter.trips(context).a))
        showWeather(WeatherNow.get())
    }

    private fun showWeather(now: Weather?) {
        if (now == shownWeather) return
        shownWeather = now
        weather.visibility = if (now == null) INVISIBLE else VISIBLE
        if (now == null) return
        sky.setImageResource(now.picture)
        degrees.text = "${now.degrees}°"
        skyName.text = now.sky
        rain.text = now.rain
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
