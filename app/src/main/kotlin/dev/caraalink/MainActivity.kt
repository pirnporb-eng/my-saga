package dev.caraalink

import android.content.Intent
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import dev.caraalink.aa.AaSessionProbe
import dev.caraalink.aa.AaTlsReceiver
import dev.caraalink.aa.AaVersionProbe
import dev.caraalink.carphone.CarPhoneService
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.ui.AboutScreen
import dev.caraalink.ui.AdvancedScreen
import dev.caraalink.ui.CarPhoneScreen
import dev.caraalink.ui.ComputerScreen
import dev.caraalink.ui.LinkScreen
import dev.caraalink.ui.HelpScreen
import dev.caraalink.ui.HomeScreen
import dev.caraalink.ui.NearbyCarsScreen
import dev.caraalink.ui.SettingsScreen
import dev.caraalink.ui.SetupScreen
import dev.caraalink.ui.UpdateScreen
import dev.caraalink.ui.rememberConnection
import dev.caraalink.update.UpdateViewModel
import dev.caraalink.ui.theme.SagaTheme

enum class Screen { SETUP, HOME, SETTINGS, HELP, ABOUT, NEARBY, ADVANCED, COMPUTER, LINK, CAR_PHONE }

/** The phone app: one Compose activity; also where Android sends the car's USB attach. */
class MainActivity : ComponentActivity() {

    private val updates: UpdateViewModel by viewModels()

    companion object {
        private const val TAG = "MainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light or dark follows the phone, and the system bars follow with it.
        enableEdgeToEdge()
        Log.i(TAG, "onCreate: launch intent action=${intent?.action} extras=${intent?.extras}")
        dev.caraalink.diagnostics.CrashMarker.consumeLastCrash(this)?.let { summary ->
            Toast.makeText(this, "Restarted after a crash: $summary", Toast.LENGTH_LONG).show()
        }
        maybeAutoStartOnAttach(intent, recreated = savedInstanceState != null)
        maybeStartAaTls(intent)
        val firstScreen = when {
            AppSettings.carPhoneFor(this) != null -> Screen.CAR_PHONE
            AppSettings.setupComplete(this) -> Screen.HOME
            else -> Screen.SETUP
        }
        setContent {
            SagaTheme {
                var screen by rememberSaveable { mutableStateOf(firstScreen) }
                var fromSettings by rememberSaveable { mutableStateOf(false) }
                var nearbyFrom by rememberSaveable { mutableStateOf(Screen.HOME) }
                val back = {
                    screen = when {
                        screen == Screen.NEARBY -> nearbyFrom
                        screen == Screen.ADVANCED || screen == Screen.COMPUTER -> Screen.SETTINGS
                        screen == Screen.LINK && AppSettings.carPhoneFor(this) != null -> Screen.CAR_PHONE
                        screen == Screen.LINK -> if (AppSettings.setupComplete(this)) Screen.SETTINGS else Screen.SETUP
                        fromSettings && (screen == Screen.HELP || screen == Screen.ABOUT) -> Screen.SETTINGS
                        else -> Screen.HOME
                    }
                    if (screen == Screen.HOME) fromSettings = false
                }
                val openNearby = { from: Screen -> nearbyFrom = from; screen = Screen.NEARBY }
                BackHandler(enabled = screen != Screen.HOME && screen != Screen.SETUP && screen != Screen.CAR_PHONE) { back() }
                // Before anything else, a new version has to be installed. Not while the car is connected, because an update closes the app.
                val newVersion = updates.updater.newVersion
                val connection = rememberConnection()
                if (newVersion != null && updates.updater.isNeeded && connection.link == CarLink.NONE) {
                    UpdateScreen(updates.updater, newVersion)
                    return@SagaTheme
                }
                when (screen) {
                    Screen.SETUP -> SetupScreen(onDone = { screen = Screen.HOME }, onCarPhone = { screen = Screen.LINK })
                    Screen.HOME -> HomeScreen(
                        updater = updates.updater,
                        onOpenSettings = { screen = Screen.SETTINGS },
                        onOpenNearby = { openNearby(Screen.HOME) },
                    )
                    Screen.SETTINGS -> SettingsScreen(
                        updater = updates.updater,
                        onBack = back,
                        onHelp = { fromSettings = true; screen = Screen.HELP },
                        onAbout = { fromSettings = true; screen = Screen.ABOUT },
                        onAdvanced = { screen = Screen.ADVANCED },
                        onComputer = { screen = Screen.COMPUTER },
                        onLink = { screen = Screen.LINK },
                    )
                    Screen.LINK -> LinkScreen(onBack = back, onIsCarPhone = { screen = Screen.CAR_PHONE })
                    Screen.CAR_PHONE -> CarPhoneScreen(
                        onNormalPhone = { screen = if (AppSettings.setupComplete(this)) Screen.HOME else Screen.SETUP },
                        onNewCode = { screen = Screen.LINK },
                    )
                    Screen.COMPUTER -> ComputerScreen(onBack = back)
                    Screen.ADVANCED -> AdvancedScreen(onBack = back)
                    Screen.HELP -> HelpScreen(onBack = back, onRunSetup = { fromSettings = false; screen = Screen.SETUP })
                    Screen.ABOUT -> AboutScreen(onBack = back)
                    Screen.NEARBY -> NearbyCarsScreen(onBack = back, onConnecting = { screen = Screen.HOME })
                }
            }
        }
    }

    /**
     * Debug-build-only headless entry point for the AA TLS receiver, so it can
     * be driven over adb rather than by tapping Developer Tools:
     *
     *   adb shell am start -n app.mysaga/dev.caraalink.MainActivity --es aa_tls start \
     *       [--es aa_mode dial|listen] [--es aa_role server|client|auto] \
     *       [--ei aa_port 5277] [--es aa_host 127.0.0.1]
     *
     *   adb shell am start -n app.mysaga/dev.caraalink.MainActivity --es aa_tls stop
     *
     * Refuses to do anything outside a debuggable build, so a release APK
     * can't be poked into opening a listener from the shell.
     */
    private fun maybeStartAaTls(intent: Intent?) {
        val probe = intent?.getStringExtra("aa_probe")
        if (probe != null) {
            if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                when (probe) {
                    "stop" -> { AaVersionProbe.active?.stop(); AaSessionProbe.active?.stop() }
                    "session" -> if (AaSessionProbe.active == null) {
                        val cfg = AaSessionProbe.Config(
                            versionMajor = intent.getIntExtra("aa_vmajor", -1).takeIf { it >= 0 },
                            versionMinor = intent.getIntExtra("aa_vminor", -1).takeIf { it >= 0 },
                        )
                        AaSessionProbe(this, cfg).start()
                    }
                    else -> if (AaVersionProbe.active == null) AaVersionProbe(this).start()
                }
            }
            return
        }

        val op = intent?.getStringExtra("aa_tls") ?: return
        val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (!debuggable) {
            Log.w(TAG, "aa_tls='$op' ignored: not a debuggable build")
            return
        }

        if (op == "stop") {
            Log.i(TAG, "aa_tls: stopping receiver")
            AaTlsReceiver.active?.stop()
            Toast.makeText(this, "AA TLS receiver stopped", Toast.LENGTH_SHORT).show()
            return
        }

        if (AaTlsReceiver.active != null) {
            Log.w(TAG, "aa_tls: receiver already running, ignoring '$op'")
            Toast.makeText(this, "AA TLS receiver already running", Toast.LENGTH_SHORT).show()
            return
        }

        val mode = when (intent.getStringExtra("aa_mode")?.lowercase()) {
            "listen" -> AaTlsReceiver.Mode.LISTEN
            else -> AaTlsReceiver.Mode.DIAL
        }
        val role = when (intent.getStringExtra("aa_role")?.lowercase()) {
            "server" -> AaTlsReceiver.TlsRole.SERVER
            "client" -> AaTlsReceiver.TlsRole.CLIENT
            else -> AaTlsReceiver.TlsRole.AUTO
        }
        val config = AaTlsReceiver.Config(
            mode = mode,
            host = intent.getStringExtra("aa_host") ?: "127.0.0.1",
            port = intent.getIntExtra("aa_port", 5277),
            tlsRole = role,
        )
        Log.i(TAG, "aa_tls: starting receiver $config")
        AaTlsReceiver(this, config).start()
        Toast.makeText(this, "AA TLS receiver: ${mode.name}/${role.name}", Toast.LENGTH_SHORT).show()
    }

    private fun maybeAutoStartOnAttach(intent: Intent?, recreated: Boolean = false) {
        if (intent?.action != UsbManager.ACTION_USB_ACCESSORY_ATTACHED) return
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (dev.caraalink.ui.isRepeatedAttach(recreated || fromRecents, dev.caraalink.connection.ConnectionStateHolder.snapshot)) return
        @Suppress("DEPRECATION")
        val accessory = intent.getParcelableExtra<UsbAccessory>(UsbManager.EXTRA_ACCESSORY) ?: return
        if (AppSettings.carPhoneFor(this) != null) {
            // This phone stays in the car and only passes the cable on.
            startForegroundService(CarPhoneService.tell(this, CarPhoneService.ACTION_PLUGGED).putExtra(UsbManager.EXTRA_ACCESSORY, accessory))
            return
        }
        Log.i(TAG, "maybeAutoStartOnAttach: launched via attach intent, starting car session")
        val serviceIntent = Intent(this, UsbLinkForegroundService::class.java)
            .setAction(UsbLinkForegroundService.ACTION_START_SESSION)
            .putExtra(UsbManager.EXTRA_ACCESSORY, accessory)
        startForegroundService(serviceIntent)
    }

    // When the app is already running, picking it in the USB chooser delivers
    // the attach intent here instead of onCreate.
    override fun onResume() {
        super.onResume()
        // A search started by the car's Bluetooth has no microphone or location until the app is on screen.
        if (ConnectionStateHolder.snapshot.link != CarLink.NONE) {
            startService(Intent(this, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_APP_VISIBLE))
        }
    }

    override fun onStop() {
        super.onStop()
        updates.updater.onAppLeft()
    }

    override fun onStart() {
        super.onStart()
        updates.updater.onAppOpened()
        // Opening the app connects to the remembered car; the cable and a running attempt both win.
        // Without Nearby devices the scan can only fail; Home's Connect without a cable asks for it instead.
        val canScan = checkSelfPermission(dev.caraalink.ui.NEARBY_PERMISSION) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (canScan && AppSettings.linkedCarPhone(this) != null) {
            if (intent?.action != UsbManager.ACTION_USB_ACCESSORY_ATTACHED && dev.caraalink.ui.shouldAutoConnect(ConnectionStateHolder.snapshot, true)) {
                dev.caraalink.ui.startCarPhoneLink(this)
            }
            return
        }
        if (canScan && dev.caraalink.ui.shouldAutoConnect(dev.caraalink.connection.ConnectionStateHolder.snapshot, AppSettings.wirelessCar(this) != null)) {
            dev.caraalink.ui.startWireless(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Log.i(TAG, "onNewIntent: action=${intent.action}")
        maybeAutoStartOnAttach(intent)
        maybeStartAaTls(intent)
    }

}
