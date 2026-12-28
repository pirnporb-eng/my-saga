package app.mysaga.player

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout

const val PAGE_HOME = 0
const val PAGE_APPS = 1
const val PAGE_CHECK = 2

/** Puts the three pages and the bar together, and keeps the time and the USB line fresh. */
class MainActivity : Activity() {
    private lateinit var pager: Pager
    private lateinit var home: HomePage
    private lateinit var apps: AppsPage

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = home.refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pager = Pager(this)
        home = HomePage(this) { pager.goTo(it) }
        apps = AppsPage(this)
        val check = CheckPage(this)
        val bar = BottomBar(this, listOf("Home", "Apps", "Check")) { pager.goTo(it) }

        for (page in listOf(home, apps, check)) pager.addView(page)
        pager.onMove = bar::moveTo
        pager.onMeasured = check::showSmoothness

        setContentView(column().apply {
            addView(pager, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(76)))
        })
        home.arrive()
        check.load()
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(changes, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        })
        home.refresh()
        apps.load() // an app may have been added since
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(changes)
    }

    /** Back goes to the home page first, and then out of the app. */
    @Deprecated("The newer way needs Android 13")
    override fun onBackPressed() {
        if (pager.page == PAGE_HOME) super.onBackPressed() else pager.goTo(PAGE_HOME)
    }
}
