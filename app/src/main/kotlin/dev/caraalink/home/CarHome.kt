package dev.caraalink.home

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.mysaga.looks.Dock
import app.mysaga.looks.DockButton
import app.mysaga.looks.Fonts
import app.mysaga.looks.Pager
import app.mysaga.looks.R
import app.mysaga.looks.Spring
import app.mysaga.looks.dp

/**
 * The home screen on the car's display: a dock and two pages. It lies on top of Android Auto,
 * which keeps running below, so going back to it is instant.
 */
class CarHome(context: Context, private val openAuto: () -> Unit) : FrameLayout(context), Choreographer.FrameCallback {
    private val pager = Pager(context)
    private val home: CarHomePage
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
        home = CarHomePage(context, PhoneMusic(context), openAuto)
        settings = CarSettingsPage(context)
        status = PhoneStatus(context)
        pager.addPage(home)
        pager.addPage(settings)
        val dock = Dock(context, listOf(
            DockButton("Home", R.drawable.tile_home, HOME) { pager.goTo(HOME) },
            DockButton("Android Auto", R.drawable.tile_auto, null) { openAuto() },
            DockButton("Settings", R.drawable.tile_settings, SETTINGS) { pager.goTo(SETTINGS) },
        ))
        pager.onMove = dock::moveTo

        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setBackgroundResource(R.drawable.wallpaper)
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
            settings.refresh()
            status.refresh()
            clock.postDelayed(this, 1_000)
        }
    }

    fun showAuto(state: String) = home.showAuto(state)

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
        val size = 1f + 0.08f * (1f - shown.value)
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
        const val SETTINGS = 1
    }
}
