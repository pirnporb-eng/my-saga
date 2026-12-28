package dev.caraalink.video

import android.annotation.SuppressLint
import android.app.Presentation
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import app.mysaga.looks.Theme
import app.mysaga.looks.dp
import app.mysaga.looks.rounded
import dev.caraalink.home.CarHome
import dev.caraalink.settings.AppSettings

/**
 * Everything the car shows, in one window: a page (Android Auto or a message), the home screen
 * on top of it, and the small bar that brings the home screen back.
 */
class CarWindow(context: Context, display: Display, private val openAuto: () -> Unit, private val openMusic: () -> Unit) : Presentation(context, display) {
    private lateinit var page: FrameLayout
    private lateinit var homeBar: View
    private var themeWatcher: SharedPreferences.OnSharedPreferenceChangeListener? = null
    private var message: (() -> View)? = null

    /** Null on a tall screen, which the home screen isn't made for. */
    var home: CarHome? = null
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Theme.current = AppSettings.carTheme(context)
        val screen = context.resources.displayMetrics
        page = FrameLayout(context)
        homeBar = makeHomeBar()
        val root = FrameLayout(context)
        root.addView(page, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        if (screen.widthPixels > screen.heightPixels) {
            root.addView(homeBar, FrameLayout.LayoutParams(context.dp(220), context.dp(30), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            home = CarHome(context, openAuto, openMusic).also { root.addView(it, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)) }
        }
        setContentView(root)
    }

    override fun onStart() {
        super.onStart()
        themeWatcher = AppSettings.watchCarTheme(context, ::changeTheme)
    }

    override fun onStop() {
        super.onStop()
        themeWatcher?.let { AppSettings.stopWatching(context, it) }
    }

    private fun changeTheme() {
        Theme.current = AppSettings.carTheme(context)
        home?.changeTheme()
        message?.let(::showMessage)
    }

    /** Like [showPage], for a page with the wallpaper: a new theme makes it again. */
    fun showMessage(make: () -> View) {
        showPage(make())
        message = make
    }

    /** Replaces the page below the home screen. The home screen itself stays as it is. */
    fun showPage(view: View) {
        message = null
        page.removeAllViews()
        home?.showLive(view as? AaCarView)
        page.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    /** Tap it or swipe up from it, like on a phone. */
    @SuppressLint("ClickableViewAccessibility")
    private fun makeHomeBar() = FrameLayout(context).apply {
        contentDescription = "Home"
        val bar = View(context).apply { background = context.rounded(0xB3FFFFFF.toInt(), 3) }
        addView(bar, FrameLayout.LayoutParams(context.dp(150), context.dp(6), Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM).apply {
            bottomMargin = context.dp(7)
        })
        setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_UP) home?.open(animate = true)
            true
        }
    }
}
