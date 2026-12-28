package dev.caraalink.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.mysaga.looks.Dock
import app.mysaga.looks.DockButton
import app.mysaga.looks.Fonts
import app.mysaga.looks.Pager
import app.mysaga.looks.R
import app.mysaga.looks.Spring
import app.mysaga.looks.Theme
import app.mysaga.looks.dp
import app.mysaga.looks.repaint
import dev.caraalink.drive.DrivePage
import dev.caraalink.radio.RadioPage
import dev.caraalink.video.AaCarView

/**
 * The home screen on the car's display: a dock and four pages. It lies on top of Android Auto,
 * which keeps running below, so going back to it is instant.
 */
class CarHome(context: Context, private val openAuto: () -> Unit, openMusic: () -> Unit) : FrameLayout(context), Choreographer.FrameCallback {
    private val pager = Pager(context)
    private val home: CarHomePage
    private val drive: DrivePage
    private val radio: RadioPage
    private val settings: CarSettingsPage
    private val status: PhoneStatus

    /** 0 is hidden, 1 is fully shown. */
    private val shown = Spring(stiffness = 14f)
    private var moving = false
    private var lastFrame = 0L

    var isOpen = false
        private set

    init {
        Fonts.load(context)
        home = CarHomePage(context, PhoneMusic(context), openAuto, openMusic, openDrive = { pager.goTo(DRIVE) }, openRadio = { pager.goTo(RADIO) })
        radio = RadioPage(context)
        drive = DrivePage(context)
        settings = CarSettingsPage(context)
        status = PhoneStatus(context)
        pager.addPage(home)
        pager.addPage(drive)
        pager.addPage(radio)
        pager.addPage(settings)
        val dock = Dock(context, listOf(
            DockButton("Home", R.drawable.tile_home, HOME) { pager.goTo(HOME) },
            DockButton("Speedometer", R.drawable.tile_speed, DRIVE) { pager.goTo(DRIVE) },
            DockButton("Radio", R.drawable.tile_radio, RADIO) { pager.goTo(RADIO) },
            DockButton("Android Auto", R.drawable.tile_auto, null) { openAuto() },
            DockButton("Settings", R.drawable.tile_settings, SETTINGS) { pager.goTo(SETTINGS) },
        ))
        pager.onMove = dock::moveTo

        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setBackgroundResource(Theme.current.wallpaper)
        isClickable = true // touches must not fall through to Android Auto
        val gap = context.dp(24)
        addView(LinearLayout(context).apply {
            addView(dock, LinearLayout.LayoutParams(context.dp(92), MATCH_PARENT).apply { setMargins(gap, gap, 0, gap) })
            addView(pager, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(status, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            setMargins(0, context.dp(26), context.dp(34), 0)
        })
        visibility = GONE
    }

    private val clock = Handler(Looper.getMainLooper())
    private val everySecond = object : Runnable {
        override fun run() {
            home.refresh()
            drive.refresh()
            radio.refresh()
            status.refresh()
            clock.postDelayed(this, 1_000)
        }
    }

    /** Shows [Theme.current]. The old look, kept as a picture on top, fades away. */
    fun changeTheme() {
        val old = if (isOpen && width > 0) Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) else null
        old?.let { draw(Canvas(it)) }
        setBackgroundResource(Theme.current.wallpaper)
        settings.themeChanged()
        repaint()
        if (old == null) return
        val before = ImageView(context).apply { setImageBitmap(old) }
        addView(before, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        before.animate().alpha(0f).setDuration(450).withEndAction { removeView(before) }.start()
    }

    fun showAuto(state: String) = home.showAuto(state)

    /** Android Auto's view below this one, for the live window. Null while it is closed. */
    fun showLive(auto: AaCarView?) = home.showLive(auto)

    fun open(animate: Boolean) {
        if (isOpen) return
        isOpen = true
        pager.goTo(HOME)
        visibility = VISIBLE
        clock.removeCallbacks(everySecond)
        everySecond.run()
        if (animate) {
            moveTo(1f)
        } else {
            shown.start(1f, 1f, 0f)
            place()
            home.arrive()
        }
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        clock.removeCallbacks(everySecond)
        moveTo(0f)
    }

    // --- movement ---

    private fun moveTo(target: Float) {
        shown.start(shown.value, target, shown.speed)
        if (moving) return
        moving = true
        lastFrame = 0L
        setLayerType(LAYER_TYPE_HARDWARE, null) // one picture fades, instead of every view in it
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(nanos: Long) {
        if (!moving) return
        val seconds = if (lastFrame == 0L) 1f / 60 else (nanos - lastFrame) / 1e9f
        lastFrame = nanos
        val arrived = shown.step(seconds.coerceAtMost(0.1f))
        place()
        if (!arrived) {
            Choreographer.getInstance().postFrameCallback(this)
            return
        }
        stopMoving()
        if (!isOpen) visibility = GONE // hidden, it costs nothing
    }

    private fun place() {
        alpha = shown.value.coerceIn(0f, 1f)
        val size = 1f + 0.3f * (1f - shown.value) // as if one goes in through the live window
        scaleX = size
        scaleY = size
    }

    private fun stopMoving() {
        moving = false
        Choreographer.getInstance().removeFrameCallback(this)
        setLayerType(LAYER_TYPE_NONE, null)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopMoving()
        clock.removeCallbacks(everySecond)
    }

    private companion object {
        const val HOME = 0
        const val DRIVE = 1
        const val RADIO = 2
        const val SETTINGS = 3
    }
}
