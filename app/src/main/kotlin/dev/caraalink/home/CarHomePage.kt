package dev.caraalink.home

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.column
import app.mysaga.looks.dp
import app.mysaga.looks.frost
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.rounded
import dev.caraalink.settings.AppSettings
import dev.caraalink.video.AaCarView

/** The first page: the widgets of [look], as the driver arranged them, and the buttons to change them. */
class CarHomePage(
    context: Context,
    private val look: HomeLook,
    private val music: PhoneMusic,
    private val doors: Doors,
    /** The buttons need the place of the signal and the battery. */
    private val onEditing: (Boolean) -> Unit,
) : FrameLayout(context) {
    private var autoState = ""
    private var liveAuto: AaCarView? = null
    private val board = HomeBoard(context, AppSettings.homePage(context, look), ::make)
    private val words = context.label("", 21, Colors.TEXT, Fonts.title)
    private val bar = bar()
    private var choices: View? = null
    private val hideWords = Runnable { if (board.editing) words.text = TITLE else bar.visibility = GONE }

    init {
        clipChildren = false
        clipToPadding = false
        val gap = context.dp(24)
        setPadding(gap, context.dp(18), gap, gap)
        addView(board, LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { topMargin = context.dp(54) })
        addView(bar, LayoutParams(MATCH_PARENT, context.dp(42)))
        bar.visibility = GONE
        board.mayEdit = ::mayEdit
        board.onChanged = { AppSettings.setHomePage(context, look, it) }
        board.onEditing = { on ->
            removeCallbacks(hideWords)
            words.text = TITLE
            buttons.visibility = VISIBLE
            bar.visibility = if (on) VISIBLE else GONE
            if (!on) closeChoices()
            onEditing(on)
        }
    }

    private fun make(spot: Spot) = makeWidget(context, spot, music, doors).also { widget ->
        if (widget is MapWidget) {
            widget.view.say(autoState)
            widget.view.show(liveAuto)
        }
        if (widget is AutoWidget) widget.say(autoState)
    }

    fun arrive() = board.arrive()

    fun showAuto(state: String) {
        autoState = state
        (board.widget(Widget.MAP) as? MapWidget)?.view?.say(state)
        (board.widget(Widget.AUTO) as? AutoWidget)?.say(state)
    }

    fun showLive(auto: AaCarView?) {
        liveAuto = auto
        (board.widget(Widget.MAP) as? MapWidget)?.view?.show(auto)
    }

    /** Called every second while the page can be seen. */
    fun refresh() {
        if (board.editing && !AppSettings.unlockWhileMoving(context) && !isStanding(GpsSpeed.kmh())) stopEditing()
        board.refresh()
    }

    fun stopEditing() = board.stopEditing()

    // --- editing ---

    private lateinit var buttons: View

    private fun bar(): LinearLayout {
        val right = LinearLayout(context).apply {
            addView(pill("+ Add", GLASS) { if (choices == null) openChoices() else closeChoices() })
            addView(pill("Reset", GLASS) {
                closeChoices()
                board.reset(look.start)
            })
            addView(pill("Done", BLUE) { stopEditing() })
        }
        buttons = right
        return LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(words, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(right)
        }
    }

    private fun pill(name: String, color: Int, press: () -> Unit) = context.label(name, 20, Colors.TEXT, Fonts.title).apply {
        gravity = Gravity.CENTER
        background = context.rounded(color, 21)
        setPadding(context.dp(22), 0, context.dp(22), 0)
        layoutParams = LinearLayout.LayoutParams(WRAP_CONTENT, context.dp(42)).apply { leftMargin = context.dp(12) }
        onPress(press)
    }

    /** Only while the car stands still, because arranging widgets takes the eyes off the road. The driver can lift this in Settings. */
    private fun mayEdit(): Boolean {
        val kmh = GpsSpeed.kmh()
        if (isStanding(kmh) || AppSettings.unlockWhileMoving(context)) return true
        buttons.visibility = GONE
        say(if (kmh == null) "Waiting for GPS" else "Stop the car first")
        return false
    }

    private fun say(what: String) {
        words.text = what
        bar.visibility = VISIBLE
        removeCallbacks(hideWords)
        postDelayed(hideWords, 3_000)
    }

    private fun openChoices() {
        val missing = Widget.entries - board.page.map(Spot::widget).toSet()
        if (missing.isEmpty()) return say("Everything is on the page")
        choices = context.column().apply {
            frost(30)
            isClickable = true
            val edge = context.dp(20)
            setPadding(edge, edge, edge, edge)
            addView(context.label("Add a widget", 22, Colors.TEXT, Fonts.title))
            missing.chunked(2).forEach { two ->
                addView(LinearLayout(context).apply { two.forEach { addView(choice(it)) } })
            }
        }.also { addView(it, LayoutParams(context.dp(480), WRAP_CONTENT, Gravity.CENTER)) }
    }

    private fun choice(widget: Widget) = context.label(widget.title, 21, Colors.TEXT, Fonts.title).apply {
        gravity = Gravity.CENTER
        background = context.rounded(GLASS, 20)
        layoutParams = LinearLayout.LayoutParams(0, context.dp(62), 1f).apply { setMargins(context.dp(5), context.dp(12), context.dp(5), 0) }
        onPress {
            closeChoices()
            if (!board.add(widget)) say("No room. Remove one or make one smaller")
        }
    }

    private fun closeChoices() {
        choices?.let(::removeView)
        choices = null
    }

    internal companion object {
        private const val TITLE = "Move your widgets"
        private const val STOPPED_KMH = 3
        private val GLASS = Color.parseColor("#4DFFFFFF")
        private val BLUE = Color.parseColor("#0A62F0")

        /** An unknown speed counts as driving. */
        fun isStanding(kmh: Int?) = kmh != null && kmh <= STOPPED_KMH
    }
}
