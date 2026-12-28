package app.mysaga.player

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import android.widget.Toast

/** Puts the header, the home pages, the panels and the bottom bar together. */
class MainActivity : Activity() {
    private val screen = Handler(Looper.getMainLooper())
    private lateinit var icons: Icons
    private lateinit var store: LayoutStore
    private var layout: Layout? = null

    private lateinit var header: Header
    private lateinit var home: HomeView
    private lateinit var panels: PanelHost
    private lateinit var bar: ShortcutBar
    private lateinit var appsPanel: AppsPanel
    private lateinit var clockPanel: ClockPanel
    private lateinit var checkPanel: CheckPanel

    private lateinit var homeButton: Item
    private lateinit var own: List<Item>
    private var apps = emptyList<Item>()

    private val changes = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        icons = Icons(this)
        store = LayoutStore(this)
        layout = store.load()

        header = Header(this, ::goHome)
        home = HomeView(this, ::askAbout)
        panels = PanelHost(this, home)
        bar = ShortcutBar(this, ::askAbout)
        appsPanel = AppsPanel(this, ::askAbout)
        clockPanel = ClockPanel(this)
        checkPanel = CheckPanel(this)
        home.pager.onMeasured = checkPanel::showSmoothness

        homeButton = Item(ITEM_HOME, "Home", icons.home(), ::goHome)
        own = listOf(
            Item(ITEM_AUTO, "Android Auto", icons.auto()) { say("Android Auto is not in this version yet") },
            Item(ITEM_APPS, "All Apps", icons.apps()) { open(appsPanel, "All Apps") },
            Item(ITEM_CLOCK, "Clock", icons.clock()) { open(clockPanel, "Clock") },
            Item(ITEM_CHECK, "Player Check", icons.check()) { open(checkPanel, "Player Check") },
        )

        setContentView(column().apply {
            addView(header, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)))
            addView(panels, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(84)))
        })
        header.showTitle("My Saga", canGoBack = false)
        showItems()
        checkPanel.load()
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
        refresh()
        findApps() // one may have been added since
    }

    override fun onStop() {
        super.onStop()
        unregisterReceiver(changes)
    }

    /** Back closes a panel first, then goes to the first page, and then leaves the app. */
    @Deprecated("The newer way needs Android 13")
    override fun onBackPressed() {
        if (panels.open == null && home.pager.page == 0) super.onBackPressed() else goHome()
    }

    private fun refresh() {
        header.refresh()
        clockPanel.refresh()
    }

    private fun findApps() {
        Thread {
            val found = InstalledApps(this, icons).find()
            screen.post {
                val changed = found.map { it.id } != apps.map { it.id }
                if (changed) {
                    apps = found
                    if (layout == null) layout = Layout.first(found.map { it.id })
                    showItems()
                    appsPanel.show(own.filter { it.id != ITEM_APPS } + apps)
                }
            }
        }.start()
    }

    private fun showItems() {
        // Before the apps are found, the first start shows only My Saga's own items.
        val now = layout ?: Layout.first(emptyList())
        val all = (own + apps).associateBy { it.id }
        home.show(now.home.mapNotNull(all::get)) // an app that was removed is skipped
        bar.show(listOf(homeButton) + now.bar.mapNotNull(all::get))
    }

    private fun open(panel: View, title: String) {
        panels.show(panel)
        header.showTitle(title, canGoBack = true)
    }

    private fun goHome() {
        if (panels.open != null) panels.close() else home.pager.goTo(0)
        header.showTitle("My Saga", canGoBack = false)
    }

    /** Holding an icon asks where it should be. */
    private fun askAbout(item: Item) {
        val layout = layout ?: return
        if (item.id == ITEM_HOME) return
        val choices = mutableListOf<Pair<String, () -> Unit>>()
        choices += (if (item.id in layout.bar) "Remove from the bottom bar" else "Add to the bottom bar") to {
            if (!layout.toggleBar(item.id)) say("The bottom bar is full. Remove one first.")
        }
        if (item.id != ITEM_APPS) {
            choices += (if (item.id in layout.home) "Remove from Home" else "Add to Home") to { layout.toggleHome(item.id) }
        }
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(choices.map { it.first }.toTypedArray()) { _, chosen ->
                choices[chosen].second()
                store.save(layout)
                showItems()
            }
            .show()
    }

    private fun say(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()
}
