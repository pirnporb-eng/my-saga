package app.mysaga.player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import app.mysaga.looks.Dock
import app.mysaga.looks.DockButton
import app.mysaga.looks.Fonts
import app.mysaga.looks.Pager
import app.mysaga.looks.R
import app.mysaga.looks.arrive
import app.mysaga.looks.dp

/** Puts the dock and the three pages together, and keeps them fresh. */
class MainActivity : Activity() {
    private val screen = Handler(Looper.getMainLooper())
    private lateinit var apps: Apps
    private lateinit var shortcuts: Shortcuts
    private lateinit var music: Music

    private lateinit var pager: Pager
    private lateinit var home: HomePage
    private lateinit var appsPage: AppsPage
    private lateinit var settings: SettingsPage
    private var shown = emptyList<String>()

    private val minutes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = home.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.load(this)
        apps = Apps(this)
        shortcuts = Shortcuts(this, apps)
        music = Music(this)

        pager = Pager(this)
        home = HomePage(this, music, { pager.goTo(SETTINGS) }, { open(Shortcut.MUSIC) }, { goTo(APPS) })
        appsPage = AppsPage(this) { if (!apps.open(it.component)) apps.sayItFailed() }
        settings = SettingsPage(this) { if (!apps.open(Intent(Settings.ACTION_SETTINGS))) apps.sayItFailed() }
        for (page in listOf(home, appsPage, settings)) pager.addPage(page)

        val dock = Dock(this, listOf(
            DockButton("Home", R.drawable.tile_home, HOME) { goTo(HOME) },
            DockButton("Music", R.drawable.tile_music, null, hold = { choose(Shortcut.MUSIC) }) { open(Shortcut.MUSIC) },
            DockButton("Phone", R.drawable.tile_phone, null, hold = { choose(Shortcut.PHONE) }) { open(Shortcut.PHONE) },
            DockButton("All apps", R.drawable.tile_apps, APPS) { goTo(APPS) },
            DockButton("Settings", R.drawable.tile_settings, SETTINGS) { goTo(SETTINGS) },
        ))
        pager.onMove = dock::moveTo
        pager.onMeasured = { result ->
            Log.i("MySaga", "Swipe: $result")
            settings.showSmoothness(result)
        }

        val gap = dp(24)
        setContentView(LinearLayout(this).apply {
            addView(dock, LinearLayout.LayoutParams(dp(92), MATCH_PARENT).apply { setMargins(gap, gap, 0, gap) })
            addView(pager, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        })
        home.arrive()
        settings.load()
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(minutes, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        music.start()
        home.refresh()
        findApps() // one may have been added since
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(minutes)
        music.stop()
    }

    /** Back goes to the first page, and from there out of the app. */
    @Deprecated("The newer way needs Android 13")
    override fun onBackPressed() {
        if (pager.page == HOME) super.onBackPressed() else goTo(HOME)
    }

    private fun goTo(page: Int) {
        appsPage.stopChoosing()
        pager.goTo(page)
    }

    private fun open(shortcut: Shortcut) {
        if (!shortcuts.open(shortcut)) choose(shortcut)
    }

    private fun choose(shortcut: Shortcut) {
        appsPage.startChoosing("Choose an app for ${shortcut.title}") { app ->
            shortcuts.choose(shortcut, app)
            goTo(HOME)
        }
        pager.goTo(APPS)
    }

    private fun findApps() {
        Thread {
            val found = apps.find()
            val names = found.map { it.component.flattenToString() }
            screen.post {
                if (names != shown) {
                    shown = names
                    appsPage.show(found)
                    home.showApps(found)
                    screen.postDelayed(pager::prepare, 900) // after the opening movement
                }
            }
        }.start()
    }

    private companion object {
        const val HOME = 0
        const val APPS = 1
        const val SETTINGS = 2
    }
}
