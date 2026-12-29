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
import android.widget.TextView
import app.mysaga.looks.ClockView
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.R
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.picture
import dev.caraalink.drive.DrivePage
import dev.caraalink.drive.TripMeter
import dev.caraalink.radio.Radio
import dev.caraalink.weather.Weather
import dev.caraalink.weather.WeatherNow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** What a tap on a widget opens. */
class Doors(val auto: () -> Unit, val music: () -> Unit, val drive: () -> Unit, val radio: () -> Unit)

/** One card of the home page, drawn for the [size] it has now. Another size gets a new one. */
abstract class HomeWidget(protected val context: Context, protected val size: Size) {
    abstract val view: View
    protected val tall = size.high > 1

    /** Called every second while the page can be seen. Only what changed is drawn again. */
    open fun refresh() = Unit

    protected fun card(open: (() -> Unit)? = null) = context.column().apply {
        frost(30)
        val edge = context.dp(18)
        setPadding(edge, context.dp(if (tall) 18 else 12), edge, context.dp(if (tall) 18 else 12))
        gravity = Gravity.CENTER_VERTICAL
        if (open != null) onPress(open)
    }

    protected fun line(vararg parts: View) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        parts.forEach(::addView)
    }

    /** Pushes what follows to the end. */
    protected fun space() = View(context).apply { layoutParams = LinearLayout.LayoutParams(0, 0, 1f) }

    protected fun <V : View> V.at(wide: Int = WRAP_CONTENT, high: Int = WRAP_CONTENT, left: Int = 0, top: Int = 0, grow: Float = 0f) = apply {
        layoutParams = LinearLayout.LayoutParams(length(wide), length(high), grow).apply {
            leftMargin = context.dp(left)
            topMargin = context.dp(top)
        }
    }

    private fun length(value: Int) = if (value <= 0) value else context.dp(value)

    protected fun TextView.lines(most: Int) = apply {
        maxLines = most
        ellipsize = TextUtils.TruncateAt.END
    }
}

fun makeWidget(context: Context, spot: Spot, music: PhoneMusic, doors: Doors): HomeWidget = when (spot.widget) {
    Widget.MAP -> MapWidget(context, spot.size, doors)
    Widget.CLOCK -> ClockWidget(context, spot.size)
    Widget.WEATHER -> WeatherWidget(context, spot.size)
    Widget.MUSIC -> MusicWidget(context, spot.size, music, doors)
    Widget.SPEED -> SpeedWidget(context, spot.size, doors)
    Widget.RADIO -> RadioWidget(context, spot.size, doors)
    Widget.TRIPS -> TripsWidget(context, spot.size, doors)
    Widget.AUTO -> AutoWidget(context, spot.size, doors)
}

class MapWidget(context: Context, size: Size, doors: Doors) : HomeWidget(context, size) {
    override val view = LiveWindow(context, doors.auto)
}

private class ClockWidget(context: Context, size: Size) : HomeWidget(context, size) {
    private val big = size.wide > 1 && tall
    private val clock = ClockView(context, when {
        big -> if (size.wide == 2) 126 else 148
        size.wide == 2 -> 64
        else -> 56
    })
    private val date = context.label("", if (big) 27 else 17, Colors.TEXT, Fonts.title).lines(1)
    override val view = card().apply {
        addView(clock)
        addView(date.at(top = if (big) 10 else 4))
    }

    override fun refresh() {
        val now = Date()
        clock.show(SimpleDateFormat(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", Locale.ENGLISH).format(now))
        date.change(SimpleDateFormat(if (size.wide > 1) "EEEE, d MMMM" else "EEE, d MMM", Locale.ENGLISH).format(now))
    }
}

private class WeatherWidget(context: Context, size: Size) : HomeWidget(context, size) {
    private val sky = context.picture(R.drawable.weather_cloud)
    private val degrees = context.label("--", if (tall) 50 else 36, Colors.TEXT, Fonts.title)
    private val name = context.label("No weather yet", if (tall) 21 else 17, Colors.TEXT, Fonts.title).lines(2)
    private val rain = context.label("", 17, Colors.MUTED).lines(2)
    private var shown: Weather? = null
    override val view = card().apply {
        val now = line(sky.at(if (tall) 54 else 40, if (tall) 54 else 40), degrees.at(left = 12))
        if (size.wide > 1) {
            addView(line(now, context.column().apply {
                addView(name)
                addView(rain.at(top = 5))
            }.at(0, left = 22, grow = 1f)))
        } else {
            addView(now)
            addView(name.at(top = if (tall) 14 else 5))
            if (tall) addView(rain.at(top = 6))
        }
    }

    override fun refresh() {
        val now = WeatherNow.get()
        if (now == shown) return
        shown = now
        sky.setImageResource(now?.picture ?: R.drawable.weather_cloud)
        degrees.text = if (now == null) "--" else "${now.degrees}°"
        name.text = now?.sky ?: "No weather yet"
        rain.text = now?.rain.orEmpty()
    }
}

private class SpeedWidget(context: Context, size: Size, doors: Doors) : HomeWidget(context, size) {
    private val speed = context.label("", when {
        tall -> if (size.wide > 1) 130 else 90
        size.wide > 1 -> 72
        else -> 54
    }, Colors.TEXT, Fonts.clock).lines(1)
    private val note = context.label("", 17, Colors.MUTED).lines(2)
    override val view = card(doors.drive).apply {
        val unit = context.label("km/h", if (size.wide > 1 || tall) 24 else 17, Colors.TEXT, Fonts.title)
        when {
            tall -> {
                addView(speed)
                addView(unit.at(top = 4))
                addView(space().at(1, 0, grow = 1f))
                addView(note)
            }
            size.wide > 1 -> addView(line(speed, context.column().apply {
                addView(unit)
                addView(note.at(top = 5))
            }.at(left = 18)))
            else -> addView(line(speed, unit.at(left = 8)))
        }
    }

    override fun refresh() {
        val kmh = GpsSpeed.kmh()
        speed.change(kmh?.toString() ?: "--")
        note.change(if (kmh == null) "Waiting for GPS" else "Trip A " + DrivePage.km(TripMeter.trips(context).a))
    }
}

private class TripsWidget(context: Context, size: Size, doors: Doors) : HomeWidget(context, size) {
    private val a = context.label("", if (size.wide > 1 || tall) 25 else 20, Colors.TEXT, Fonts.title).lines(1)
    private val b = context.label("", if (size.wide > 1 || tall) 25 else 20, Colors.TEXT, Fonts.title).lines(1)
    override val view = card(doors.drive).apply {
        when {
            size.wide > 1 -> addView(line(named("Trip A", a).at(0, grow = 1f), named("Trip B", b).at(0, grow = 1f)))
            tall -> {
                addView(named("Trip A", a))
                addView(named("Trip B", b).at(top = 26))
            }
            else -> {
                addView(line(context.label("A", 17, Colors.MUTED).at(22), a))
                addView(line(context.label("B", 17, Colors.MUTED).at(22), b).at(top = 9))
            }
        }
    }

    private fun named(name: String, value: View) = context.column().apply {
        addView(context.label(name, 17, Colors.MUTED))
        addView(value.at(top = 5))
    }

    override fun refresh() {
        val trips = TripMeter.trips(context)
        a.change(DrivePage.km(trips.a))
        b.change(DrivePage.km(trips.b))
    }
}

/** A picture with a name and a line of news: for the radio and for the Android Auto button. */
private fun HomeWidget.fill(card: LinearLayout, picture: ImageView, name: TextView, news: TextView, size: Size) = with(card.context) {
    fun place(wide: Int, high: Int, left: Int = 0, top: Int = 0, grow: Float = 0f) =
        LinearLayout.LayoutParams(wide, high, grow).apply { setMargins(dp(left), dp(top), 0, 0) }
    val words = column().apply {
        addView(name)
        addView(news, place(WRAP_CONTENT, WRAP_CONTENT, top = 4))
    }
    if (size.high > 1) {
        card.addView(picture, place(dp(72), dp(72)))
        card.addView(View(this), place(1, 0, grow = 1f))
        card.addView(words)
    } else {
        val edge = dp(if (size.wide > 1) 72 else 46)
        card.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(picture, LinearLayout.LayoutParams(edge, edge))
            addView(words, place(0, WRAP_CONTENT, left = if (size.wide > 1) 16 else 10, grow = 1f))
        })
    }
}

private class RadioWidget(context: Context, size: Size, doors: Doors) : HomeWidget(context, size) {
    private val name = context.label("Radio", if (size.wide > 1 || tall) 24 else 19, Colors.TEXT, Fonts.title).lines(1)
    private val news = context.label("", 17, Colors.MUTED).lines(if (tall) 2 else 1)
    override val view = card(doors.radio).also { fill(it, context.picture(R.drawable.tile_radio), name, news, size) }

    override fun refresh() {
        val station = Radio.station
        name.change(station?.name ?: "Radio")
        news.change(if (station == null) "Stations" else Radio.words("Live radio"))
    }
}

class AutoWidget(context: Context, size: Size, doors: Doors) : HomeWidget(context, size) {
    private val name = context.label(if (size.wide > 1 || tall) "Android Auto" else "Auto", if (size.wide > 1 || tall) 24 else 19, Colors.TEXT, Fonts.title).lines(1)
    private val state = context.label("", 17, Colors.MUTED).lines(if (tall) 3 else 1)
    override val view = card(doors.auto).also { fill(it, context.picture(R.drawable.tile_auto), name, state, size) }

    fun say(words: String) = state.change(words)
}

private class MusicWidget(context: Context, size: Size, private val music: PhoneMusic, doors: Doors) : HomeWidget(context, size) {
    private val narrow = size.wide == 1
    private val name = context.label("Music", 20, Colors.TEXT, Fonts.title).lines(if (narrow) 1 else 2)
    private val artist = context.label("", 17, Colors.MUTED).lines(1)
    private val logo = context.picture(R.drawable.tile_music)
    private val playIcon = context.picture(R.drawable.ic_play)
    private var shownPlayer: String? = null
    private var showsPause = false
    override val view = card { if (music.isRadio) doors.radio() else doors.music() }.apply {
        val words = context.column().apply {
            addView(name)
            addView(artist.at(top = 5))
        }
        when {
            narrow -> {
                addView(logo.at(64, 64))
                addView(words.at(MATCH_PARENT, top = 12))
                addView(space().at(1, 0, grow = 1f))
                addView(buttons().at(MATCH_PARENT, 60))
            }
            tall -> {
                addView(line(logo.at(88, 88), words.at(0, left = 16, grow = 1f)))
                addView(space().at(1, 0, grow = 1f))
                addView(buttons().at(MATCH_PARENT, 76))
            }
            else -> addView(line(logo.at(72, 72), words.at(0, left = 14, grow = 1f), buttons().at(if (size.wide == 2) 176 else 240, 76, left = 8)))
        }
    }

    private fun buttons() = LinearLayout(context).apply {
        val small = if (narrow || !tall && size.wide == 2) 30 else 38
        addView(button("Previous song", context.picture(R.drawable.ic_previous), small, music::previous))
        addView(button("Play or pause", playIcon, small + 14, music::playOrPause))
        addView(button("Next song", context.picture(R.drawable.ic_next), small, music::next))
    }

    private fun button(name: String, icon: ImageView, size: Int, press: () -> Unit) = FrameLayout(context).apply {
        contentDescription = name
        layoutParams = LinearLayout.LayoutParams(0, MATCH_PARENT, 1f)
        addView(icon, FrameLayout.LayoutParams(context.dp(size), context.dp(size), Gravity.CENTER))
        onPress(press)
    }

    override fun refresh() {
        val song = music.song()
        val playing = song?.playing ?: music.somethingPlays
        name.change(song?.title ?: "Music")
        artist.change(song?.artist ?: if (playing) "Playing" else "Not playing")
        showPlayer(song?.player)
        if (playing == showsPause) return
        showsPause = playing
        playIcon.setImageResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play)
    }

    /** The logo of the app that plays, on the same white tile as other apps. A radio station's logo fills the tile, and without a logo it is My Saga's own music icon. */
    private fun showPlayer(player: String?) {
        val picture = player?.let(music::logoOf)
        val now = if (picture == null) null else player // a station's logo can come later, so then it is asked again
        if (now == shownPlayer) return
        shownPlayer = now
        val onTile = picture != null && !music.isRadio
        val edge = if (onTile) context.dp(10) else 0
        logo.setPadding(edge, edge, edge, edge)
        if (onTile) logo.setBackgroundResource(R.drawable.plate) else logo.background = null
        if (picture == null) logo.setImageResource(R.drawable.tile_music) else logo.setImageDrawable(picture)
    }
}

/** Setting the same words again would draw the page again for nothing. */
internal fun TextView.change(words: String) {
    if (text.toString() != words) text = words
}
