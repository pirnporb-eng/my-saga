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
import dev.caraalink.settings.AppSettings
import dev.caraalink.video.AaCarView
import dev.caraalink.weather.WeatherNow
import dev.caraalink.youtube.YouTubePage

/**
 * The home screen on the car's display: a dock and five pages. It lies on top of Android Auto,
 * which keeps running below, so going back to it is instant.
 */
class CarHome(context: Context, private val openAuto: () -> Unit, private val openMusic: () -> Unit) : FrameLayout(context), Choreographer.FrameCallback {
    private val pager = Pager(context)
    private val homePlace = FrameLayout(context) // holds [home], which is made again for another look
    private var home: CarHomePage
    private var homeLook = AppSettings.homeLook(context)
    private var autoState = ""
    private var liveAuto: AaCarView? = null
    private val music = PhoneMusic(context)
    private val drive: DrivePage
    private val radio: RadioPage
    private val youtube: YouTubePage
    private val pages = LinearLayout(context) // the dock and the pages
    private var stage: View? = null // a video over the whole screen
    private val settings: CarSettingsPage
    private val status: PhoneStatus

    /** 0 is hidden, 1 is fully shown. */
    private val shown = Spring(stiffness = 14f)
    private var moving = false
    private var lastFrame = 0L

    @Volatile var isOpen = false
        private set

    init {
        Fonts.load(context)
        home = makeHome()
        radio = RadioPage(context)
        youtube = YouTubePage(context, ::showStage)
        drive = DrivePage(context)
        settings = CarSettingsPage(context)
        status = PhoneStatus(context)
        homePlace.clipChildren = false
        homePlace.addView(home, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        pager.addPage(homePlace)
        pager.addPage(drive)
        pager.addPage(radio)
        pager.addPage(youtube)
        youtube.setLayerType(LAYER_TYPE_NONE, null) // a video changes all the time, so a kept picture of it only costs
        pager.addPage(settings)
        val dock = Dock(context, listOf(
            DockButton("Home", R.drawable.tile_home, HOME) { goTo(HOME) },
            DockButton("Speedometer", R.drawable.tile_speed, DRIVE) { goTo(DRIVE) },
            DockButton("Radio", R.drawable.tile_radio, RADIO) { goTo(RADIO) },
            DockButton("YouTube", R.drawable.tile_youtube, YOUTUBE) { goTo(YOUTUBE) },
            DockButton("Android Auto", R.drawable.tile_auto, null) { openAuto() },
            DockButton("Settings", R.drawable.tile_settings, SETTINGS) { goTo(SETTINGS) },
        ))
        pager.onMove = dock::moveTo

        layoutDirection = View.LAYOUT_DIRECTION_LTR
        setBackgroundResource(Theme.current.wallpaper)
        isClickable = true // touches must not fall through to Android Auto
        val gap = context.dp(24)
        pages.apply {
            addView(dock, LinearLayout.LayoutParams(context.dp(92), MATCH_PARENT).apply { setMargins(gap, gap, 0, gap) })
            addView(pager, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        }
        addView(pages, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(status, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            setMargins(0, context.dp(26), context.dp(34), 0)
        })
        visibility = GONE
    }

    private val clock = Handler(Looper.getMainLooper())
    private val everySecond = object : Runnable {
        override fun run() {
            // Work for pages that can't be seen would make a playing video miss pictures.
            if (!youtube.isPlayable) refreshPages()
            youtube.refresh(inFront = pager.page == YOUTUBE)
            status.refresh()
            clock.postDelayed(this, 1_000)
        }
    }

    private fun refreshPages() {
        WeatherNow.refresh(context)
        home.refresh()
        drive.refresh()
        radio.refresh()
    }

    private fun makeHome() = CarHomePage(
        context, homeLook, music,
        Doors(openAuto, openMusic, drive = { goTo(DRIVE) }, radio = { goTo(RADIO) }),
        onEditing = { status.visibility = if (it) INVISIBLE else VISIBLE },
    )

    private fun goTo(page: Int) {
        home.stopEditing()
        if (page != YOUTUBE && youtube.isPlayable) refreshPages()
        pager.goTo(page)
        youtube.refresh(inFront = page == YOUTUBE)
    }

    private fun showStage(view: View?) {
        stage?.let(::removeView)
        stage = view
        if (view != null) addView(view, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        // The video covers everything, so the phone doesn't have to draw what is below it.
        pages.visibility = if (view != null) INVISIBLE else VISIBLE
        status.visibility = pages.visibility
    }

    /** YouTube is on the screen, so Android Auto below it can't be seen. */
    val coversAuto get() = isOpen && youtube.isPlayable

    /** The car's Home button while this is open already. */
    fun goHome() = goTo(HOME)

    /** The car's Back button. False when there is nothing to go back to. */
    fun goBack(): Boolean = pager.page == YOUTUBE && youtube.goBack()

    private fun changeHome(look: HomeLook) {
        home.stopEditing()
        home.showLive(null)
        homeLook = look
        home = makeHome()
        home.showAuto(autoState)
        home.showLive(liveAuto)
        homePlace.removeAllViews()
        homePlace.addView(home, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** Shows [Theme.current] and the chosen home screen. The old look, kept as a picture on top, fades away. */
    fun changeLook() {
        val old = if (isOpen && width > 0) Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) else null
        old?.let { draw(Canvas(it)) }
        setBackgroundResource(Theme.current.wallpaper)
        AppSettings.homeLook(context).let { if (it != homeLook) changeHome(it) }
        settings.themeChanged()
        repaint()
        if (old == null) return
        val before = ImageView(context).apply { setImageBitmap(old) }
        addView(before, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        before.animate().alpha(0f).setDuration(450).withEndAction { removeView(before) }.start()
    }

    fun showAuto(state: String) {
        autoState = state
        home.showAuto(state)
    }

    /** Android Auto's view below this one, for the live window. Null while it is closed. */
    fun showLive(auto: AaCarView?) {
        liveAuto = auto
        home.showLive(auto)
    }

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
        home.stopEditing()
        youtube.leave()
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
        youtube.destroy()
    }

    private companion object {
        const val HOME = 0
        const val DRIVE = 1
        const val RADIO = 2
        const val YOUTUBE = 3
        const val SETTINGS = 4
    }
}
