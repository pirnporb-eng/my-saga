package dev.caraalink.preview

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import dev.caraalink.link.CarScreenInfo
import dev.caraalink.video.CarDisplay
import dev.caraalink.video.CarScreen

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
        intent.getStringExtra("key")?.let { car.homeKey(back = it == "BACK") }
    }

    private fun show(screen: String) = if (screen == "AA") showAuto() else car.showStatus(CarScreen.valueOf(screen))

    private fun showAuto() {
        car.showAa(1280, 720, onSurface = { it?.let(::paintStandIn) }, onTouch = { _, _, _ -> })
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

    private fun paintStandIn(surface: Surface) {
        val canvas = surface.lockCanvas(null)
        canvas.drawColor(Color.rgb(24, 32, 44))
        val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 44f; textAlign = Paint.Align.CENTER }
        canvas.drawText("Android Auto runs here", 640f, 370f, words)
        surface.unlockCanvasAndPost(canvas)
    }

    override fun onDestroy() {
        car.release()
        music.release()
        super.onDestroy()
    }
}
