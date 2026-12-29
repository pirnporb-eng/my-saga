package dev.caraalink.video

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import dev.caraalink.computer.Pinch
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.home.GpsSpeed
import dev.caraalink.radio.Radio
import dev.caraalink.settings.AppSettings
import android.view.MotionEvent
import android.view.Surface
import android.view.WindowManager

/**
 * Owns what the car sees. One private virtual display (never seen by DeX)
 * renders into the encoder's surface and shows the home screen, Android Auto or a message.
 * All work happens on the main thread.
 */
class CarDisplay(
    private val context: Context,
    private val onOpenAa: () -> Unit,
    private val onOpenMusic: () -> Unit = {},
) {
    enum class Mode { STATUS, AA }

    private val main = Handler(Looper.getMainLooper())
    private val logger = DiagnosticLogger(context, "car-display")
    private val gps = GpsSpeed(context)
    private var carDisplay: VirtualDisplay? = null
    @Volatile private var window: CarWindow? = null
    /** Remembered when the window has to be made again. */
    private var homeWasOpen: Boolean? = null
    @Volatile var mode = Mode.STATUS
        private set
    /** Last status screen shown; stays put while Android Auto is on screen. */
    @Volatile var screen = CarScreen.STARTING
        private set
    private var touchDownAt = 0L

    /** Point the car display at a (new) encoder surface of [w]x[h]. */
    fun attach(surface: Surface, w: Int, h: Int) = main.post {
        val dpi = (minOf(w, h) / 720f * 213).toInt().coerceIn(120, 320)
        val existing = carDisplay
        if (existing == null) {
            val dm = context.getSystemService(DisplayManager::class.java)
            carDisplay = dm.createVirtualDisplay("CarAALink", w, h, dpi, surface, 0)
            if (carDisplay == null) logger.log("createVirtualDisplay returned null -- the car gets no picture")
            gps.start()
        } else {
            val now = window?.context?.resources?.displayMetrics
            if (now != null && (now.widthPixels != w || now.heightPixels != h)) closeWindow() // it was laid out for the old size
            existing.resize(w, h, dpi)
            existing.surface = surface
        }
        showCurrent()
    }

    fun showStatus(screen: CarScreen) = main.post {
        this.screen = screen
        mode = Mode.STATUS
        showCurrent()
    }

    /**
     * Shows a live Android Auto session at [videoWidth]x[videoHeight] (the
     * resolution actually negotiated with the phone -- see
     * AaServiceDiscovery.configFromSettings()). [onSurface]/[onTouch] wire
     * the decoder and touch forwarding; the caller (CarSession) owns the
     * actual AaSessionProbe/AaVideoDecoder/AaAudioPlayer.
     */
    fun showAa(
        videoWidth: Int,
        videoHeight: Int,
        widthMargin: Int = 0,
        heightMargin: Int = 0,
        onSurface: (Surface?) -> Unit,
        onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
    ) = main.post {
        aaVideoSize = videoWidth to videoHeight
        aaMargin = widthMargin to heightMargin
        aaOnSurface = onSurface
        aaOnTouch = onTouch
        mode = Mode.AA
        showCurrent()
    }

    private var aaVideoSize: Pair<Int, Int>? = null
    private var aaMargin: Pair<Int, Int> = 0 to 0
    private var aaOnSurface: ((Surface?) -> Unit)? = null
    private var aaOnTouch: ((pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit)? = null

    private fun showCurrent() {
        val window = window ?: openWindow() ?: return
        val video = aaVideoSize
        if (mode == Mode.AA && video != null) {
            window.showPage(aaView(window.context, video))
        } else {
            mode = Mode.STATUS
            val now = screen
            window.showMessage { CarStatusView(window.context, now, onOpenAa) }
        }
        window.home?.showAuto(autoState(mode, screen))
        // Android Auto was closed, so there is nothing to see below the home screen.
        if (mode == Mode.STATUS && screen == CarScreen.CLOSED) window.home?.open(animate = true)
    }

    private fun closeWindow() {
        homeWasOpen = window?.home?.isOpen
        window?.dismiss()
        window = null
    }

    private fun openWindow(): CarWindow? {
        val display = carDisplay?.display ?: return null
        return try {
            CarWindow(context, display, ::openAuto, ::openMusic).also {
                it.show()
                window = it
                if (homeWasOpen ?: !AppSettings.openAutoFirst(context)) it.home?.open(animate = false)
            }
        } catch (e: WindowManager.InvalidDisplayException) {
            logger.log("car window failed: $e")
            null
        }
    }

    /** From the home screen to Android Auto, or to the message that says what it still needs. */
    private fun openAuto() {
        if (mode == Mode.STATUS && screen == CarScreen.CLOSED) onOpenAa()
        window?.home?.close()
    }

    /** The same, and Android Auto goes on to the music app that was used last. */
    private fun openMusic() {
        openAuto()
        onOpenMusic()
    }

    /** Something else covers all of Android Auto. */
    val coversAuto get() = window?.home?.coversAuto == true

    /** The car's own Home and Back buttons. False when there is no home screen to show. */
    fun homeKey(back: Boolean): Boolean {
        val home = window?.home ?: return false
        main.post {
            when {
                !home.isOpen -> home.open(animate = true)
                !back -> home.goHome()
                !home.goBack() -> openAuto()
            }
        }
        return true
    }

    private fun aaView(context: Context, video: Pair<Int, Int>) = AaCarView(
        context, video.first, video.second, aaMargin.first, aaMargin.second,
        onSurface = { s -> aaOnSurface?.invoke(s) },
        onTouch = { pointers, actionIndex, action -> aaOnTouch?.invoke(pointers, actionIndex, action) },
    )

    /** Car touch in car-display pixels, delivered to whatever is on screen. */
    fun touch(action: Int, x: Float, y: Float) = main.post {
        val view = window?.window?.decorView ?: return@post
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) touchDownAt = now
        val ev = MotionEvent.obtain(touchDownAt, now, action, x, y, 0)
        view.dispatchTouchEvent(ev)
        ev.recycle()
    }

    /** Zooms Android Auto. My Saga's own pages can't zoom, and two fingers there would press things. */
    fun zoom(x: Float, y: Float, bigger: Float) = main.post {
        val view = window?.window?.decorView ?: return@post
        if (window?.home?.isOpen == true || mode != Mode.AA) return@post
        pinch.zoom(x * view.width, y * view.height, bigger)
    }

    private val pinch = Pinch(
        width = { window?.window?.decorView?.width ?: 0 },
        height = { window?.window?.decorView?.height ?: 0 },
        touch = { window?.window?.decorView?.dispatchTouchEvent(it) },
    )

    /** Draws the current screen again, so a still picture still gives the encoder a fresh frame. */
    fun redraw() = main.post { window?.window?.decorView?.invalidate() }

    fun release() = main.post {
        gps.stop()
        Radio.stop() // the drive is over
        pinch.stop()
        window?.dismiss()
        window = null
        carDisplay?.release()
        carDisplay = null
    }

    companion object {
        /** What the Android Auto widget on the home screen says. */
        internal fun autoState(mode: Mode, screen: CarScreen) = when {
            mode == Mode.AA -> "Tap to open"
            screen == CarScreen.STARTING -> "Getting ready"
            screen == CarScreen.WAITING -> "Needs a tap on your phone"
            screen == CarScreen.NOT_RESPONDING -> "Not answering. Tap for help."
            else -> "Tap to start"
        }
    }
}
