package dev.caraalink.preview

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import dev.caraalink.computer.PretendDrive
import dev.caraalink.link.CarScreenInfo
import dev.caraalink.parked.MapPicture
import dev.caraalink.parked.Parked
import dev.caraalink.radio.Radio
import dev.caraalink.radio.STATIONS
import dev.caraalink.radio.Station
import dev.caraalink.video.CarDisplay
import dev.caraalink.video.CarScreen
import dev.caraalink.weather.WeatherNow
import dev.caraalink.youtube.YouTubeSite

/**
 * Debug builds only: shows on the phone what the car would show, through the same [CarDisplay], and passes
 * touches on. There is no car or Android Auto here, so a plain picture stands in for Android Auto.
 * Open it with: adb shell am start -n app.mysaga/dev.caraalink.preview.CarPreviewActivity --es screen AA --ei width 1024 --ei height 600
 */
class CarPreviewActivity : Activity() {
    private lateinit var car: CarDisplay
    private lateinit var music: MediaSession
    private val carWidth by lazy { intent.getIntExtra("width", 1024) }
    private val carHeight by lazy { intent.getIntExtra("height", 600) }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CarScreenInfo.update(carWidth, carHeight, 0)
        intent.getStringExtra("weather")?.let { WeatherNow.site = it }
        intent.getStringExtra("youtube")?.let { YouTubeSite.home = it }
        PretendDrive.start(this) // it stands still, so the widgets can be moved
        playPretendSong()
        car = CarDisplay(this, onOpenAa = ::showAuto)
        val view = SurfaceView(this)
        view.holder.setFixedSize(carWidth, carHeight)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) = Unit
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                car.attach(holder.surface, width, height)
                show(intent.getStringExtra("screen") ?: "AA")
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
        })
        view.setOnTouchListener { v, event ->
            if (event.actionMasked in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) {
                car.touch(event.actionMasked, event.x * carWidth / v.width, event.y * carHeight / v.height)
            }
            true
        }
        setContentView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra("screen")?.let(::show)
        intent.getStringExtra("radio")?.let { Radio.play(this, Station("Era", STATIONS[2].logo, listOf(it))) }
        intent.getStringExtra("park")?.let {
            MapPicture.site = it
            Parked.driveEnded(this)
        }
        intent.getStringExtra("zoom")?.let { car.zoom(0.5f, 0.5f, it.toFloat()) }
        if (intent.hasExtra("kmh")) PretendDrive.setKmh(intent.getIntExtra("kmh", 0))
        intent.getStringExtra("key")?.let { car.homeKey(back = it == "BACK") }
    }

    private fun show(screen: String) = if (screen == "AA") showAuto() else car.showStatus(CarScreen.valueOf(screen))

    private fun showAuto() {
        car.showAa(1280, 720, onSurface = { it?.let(::paintStandIn) }, onTouch = { fingers, which, action -> Log.i("Preview", "touch $action finger $which at $fingers") })
    }

    /** Stands in for a music app. The logo is My Saga's own, because this app is the one that says it plays. */
    private fun playPretendSong() {
        music = MediaSession(this, "preview").apply {
            setMetadata(MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, "A song with quite a long name")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "Example artist").build())
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = say(PlaybackState.STATE_PLAYING)
                override fun onPause() = say(PlaybackState.STATE_PAUSED)
            })
            isActive = true
        }
        say(PlaybackState.STATE_PLAYING)
    }

    private fun say(state: Int) = music.setPlaybackState(PlaybackState.Builder()
        .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE).setState(state, 0, 1f).build())

    /** A pretend map with a road that moves, to see that the live window is really live. */
    private fun paintStandIn(surface: Surface) {
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 34f }
        val started = SystemClock.uptimeMillis()
        // On a thread of its own, like the real video decoder. On the main thread it would wait for a window that waits for it.
        val hands = HandlerThread("pretend-map").run { start(); Handler(looper) }
        val draw = object : Runnable {
            override fun run() {
                if (!surface.isValid) return hands.looper.quit()
                val gone = (SystemClock.uptimeMillis() - started) / 12f
                val canvas = surface.lockCanvas(null)
                canvas.drawColor(Color.rgb(27, 36, 48))
                line.color = Color.rgb(51, 64, 79)
                line.strokeWidth = 14f
                for (i in -1..5) {
                    val y = i * 180f + gone % 180f
                    canvas.drawLine(0f, y, 1280f, y + 60f, line)
                    canvas.drawLine(i * 260f + 60f, 0f, i * 260f + 120f, 720f, line)
                }
                line.color = Color.rgb(62, 155, 255)
                line.strokeWidth = 24f
                canvas.drawLine(690f, 720f, 720f, 0f, line)
                canvas.drawCircle(700f, 480f, 34f, words)
                canvas.drawText("Pretend map", 60f, 80f, words)
                surface.unlockCanvasAndPost(canvas)
                hands.postDelayed(this, 33)
            }
        }
        hands.post(draw)
    }

    override fun onDestroy() {
        car.release()
        PretendDrive.stop(this)
        music.release()
        super.onDestroy()
    }
}
