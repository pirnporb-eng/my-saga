package dev.caraalink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import dev.caraalink.link.CarSession
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.caraalink.MainActivity
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.R
import dev.caraalink.parked.Parked
import dev.caraalink.settings.AppSettings
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.WirelessPhase
import dev.caraalink.carphone.CarPhoneHealth
import dev.caraalink.carphone.OwnPhoneLink
import dev.caraalink.computer.ComputerKey
import dev.caraalink.computer.ComputerLink
import dev.caraalink.computer.Order
import dev.caraalink.computer.PretendDrive
import dev.caraalink.diagnostics.AdbHandshakeProbe
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.link.QdTransport
import dev.caraalink.link.SocketTransport
import dev.caraalink.wireless.CarHello
import dev.caraalink.wireless.CarMatch
import dev.caraalink.wireless.NearbyDevice
import dev.caraalink.wireless.RememberedCar
import dev.caraalink.wireless.WirelessLink
import dev.caraalink.wireless.findCar
import java.net.InetAddress
import dev.caraalink.diagnostics.UsbSnifferDiagnostic

/**
 * Keeps the USB link alive while the app is backgrounded (screen off is
 * expected and fine — see claude/roadmap.md; this does NOT force the screen
 * on, only holds a partial wake lock so the CPU doesn't doze mid-read).
 * Currently only drives [UsbSnifferDiagnostic]; swap in the real protocol
 * once Phase 3 lands.
 */
class UsbLinkForegroundService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var sniffer: UsbSnifferDiagnostic? = null
    private var adbProbe: AdbHandshakeProbe? = null
    private var session: CarSession? = null
    private var pendingAccessory: UsbAccessory? = null
    private var resumeActiveMode: ((UsbAccessory) -> Unit)? = null
    private var detachStopRunnable: Runnable? = null

    /** The car showed a picture at least once, so this was a real drive. */
    @Volatile private var hadCar = false

    // Confirmed from real logs (chatgpt-status.md "EIO" findings): the
    // Mirror transport dies with "read failed: EIO" after sustained use,
    // at a different request count every time -- not a fixed timeout or
    // counter, looks like CarbitLink itself dropping the link. Previously
    // this always fell straight to stopSelfCleanly(), which is the actual
    // mechanism behind the long-standing "have to manually toggle head
    // unit server" complaint. The accessory is usually still physically
    // attached when this happens (unlike a real unplug, which the
    // detachReceiver below already handles separately with its own grace
    // period) -- reusing the already-granted [pendingAccessory] avoids
    // re-triggering Android's accessory chooser (see maybeScheduleReconnect's
    // comment for why a *fresh* openAccessory() retry loop was avoided
    // before). Capped and backed off so a permanently-dead link still gives
    // up instead of retrying forever.
    private var transportReconnectAttempts = 0
    private var transportReconnectRunnable: Runnable? = null
    private var stopping = false

    private val wirelessLog by lazy { DiagnosticLogger(this, "wireless") }
    private val phoneLog by lazy { DiagnosticLogger(this, "phone") }
    private var wirelessLink: WirelessLink? = null
    private var wirelessTarget: RememberedCar? = null
    private var connectingTo: String? = null
    private var carHost: CarAddress? = null
    private var wirelessStreamed = false
    private var wirelessTimeout: Runnable? = null
    private var reconnectUntil = 0L

    private data class CarAddress(val host: String, val local: InetAddress?, val port: Int?)

    private val stateListener: (ConnectionSnapshot) -> Unit = {
        updateNotification(it)
        // A reconnect that streams again refills the budget; a dead link never streams, so it still gives up.
        if (it.phase == ConnectionPhase.STREAMING && it.link == CarLink.WIRELESS && it.wireless != WirelessPhase.IDLE) {
            handler.post { onWirelessStreaming() }
        }
        if (it.phase == ConnectionPhase.STREAMING && !carPhoneTest) {
            if (!hadCar) Parked.driveStarted(applicationContext)
            hadCar = true
            handler.post { transportReconnectAttempts = 0 }
            AppSettings.setCarConnectedOnce(this)
        }
    }

    // Shouldn't keep running (and showing a notification) indefinitely once
    // actually unplugged from the car -- 30s grace in case it's a brief
    // reseat, then quietly stop: no lingering service, no lingering AA
    // reconnect loop, notification gone.
    private val detachReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Log.i(TAG, "USB_ACCESSORY_DETACHED -- stopping in 30s unless reattached")
            detachStopRunnable?.let { handler.removeCallbacks(it) }
            val runnable = Runnable {
                Log.i(TAG, "detachStopRunnable: still unplugged after 30s, stopping")
                stopping = true
                stopSelfCleanly()
            }
            detachStopRunnable = runnable
            handler.postDelayed(runnable, 30_000L)
        }
    }

    // Testers report car blackouts on screen lock; this puts the lock next to them in the log.
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) =
            phoneLog.log(intent.action.orEmpty().substringAfterLast('.'))
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        })
        ConnectionStateHolder.addListener(stateListener)
        val filter = IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(detachReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(detachReceiver, filter)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "onStartCommand: action=${intent?.action}")
        when (intent?.action) {
            ACTION_START_SNIFFER -> handleStart(intent) { accessory -> beginSniffing(accessory) }
            ACTION_START_ADB_PROBE -> handleStart(intent) { accessory -> beginAdbProbe(accessory) }
            ACTION_START_SESSION -> {
                handleStart(intent) { accessory -> beginSession(accessory) }
            }
            ACTION_START_WIRELESS -> {
                val address = intent.getStringExtra(EXTRA_CAR_ADDRESS)
                val target = address?.let { RememberedCar(intent.getStringExtra(EXTRA_CAR_NAME) ?: it, it) }
                    ?: AppSettings.wirelessCar(this)
                beginWireless(target, patient = intent.getBooleanExtra(EXTRA_PATIENT, false))
            }
            ACTION_START_COMPUTER -> beginComputer()
            ACTION_START_CAR_PHONE -> beginCarPhone(patient = intent.getBooleanExtra(EXTRA_PATIENT, false))
            ACTION_APP_VISIBLE -> {
                // Only upgrades a running link; a service started for nothing goes away again.
                if (ConnectionStateHolder.snapshot.link != CarLink.NONE) startForegroundWithMic() else stopSelf()
            }
            ACTION_STOP -> {
                Log.i(TAG, "onStartCommand: ACTION_STOP")
                stopping = true
                stopSelfCleanly()
            }
        }
        return START_NOT_STICKY
    }

    private fun handleStart(intent: Intent, begin: (UsbAccessory) -> Unit) {
        val accessory = intent.getParcelableExtra<UsbAccessory>(UsbManager.EXTRA_ACCESSORY)
        if (accessory == null) {
            Log.w(TAG, "handleStart: ${intent.action} with no EXTRA_ACCESSORY")
            return
        }
        Log.i(TAG, "handleStart: ${intent.action} with accessory=${accessory.manufacturer}/${accessory.model}")
        pendingAccessory = accessory
        // The cable wins: drop any wireless search or test before the cable session starts.
        closeWireless(disconnect = true)
        closeCarPhone()
        closeComputer()
        detachStopRunnable?.let { handler.removeCallbacks(it) }
        detachStopRunnable = null
        // A fresh connect request from outside (user action, accessory
        // attach) -- not an internal transport-failure retry -- so the
        // backoff/stop state from any earlier reconnect attempt no longer
        // applies.
        transportReconnectRunnable?.let { handler.removeCallbacks(it) }
        transportReconnectRunnable = null
        transportReconnectAttempts = 0
        stopping = false
        // CRASH SEEN ON REAL HARDWARE (claude/roadmap.md): starting a
        // connectedDevice-typed foreground service throws SecurityException
        // once the accessory's permission grant has lapsed (e.g. it was
        // unplugged between the intent being sent and this running). Don't
        // let that take the whole app down.
        val started = try {
            startForegroundWithMic()
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "startForeground(connectedDevice) refused -- accessory permission likely lapsed", e)
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.ERROR, lastError = "No USB accessory permission") }
            stopSelf()
            false
        }
        if (started) {
            acquireWakeLock()
            begin(accessory)
        }
    }

    private fun beginSniffing(accessory: UsbAccessory) {
        Log.i(TAG, "beginSniffing: ${accessory.manufacturer}/${accessory.model}")
        adbProbe?.stop()
        sniffer?.stop()
        val s = UsbSnifferDiagnostic(this)
        sniffer = s
        resumeActiveMode = ::beginSniffing
        s.start(accessory)
    }

    private fun beginAdbProbe(accessory: UsbAccessory) {
        Log.i(TAG, "beginAdbProbe: ${accessory.manufacturer}/${accessory.model}")
        sniffer?.stop()
        adbProbe?.stop()
        val p = AdbHandshakeProbe(this)
        adbProbe = p
        resumeActiveMode = ::beginAdbProbe
        p.start(accessory)
    }

    private fun beginSession(accessory: UsbAccessory) {
        // Stop a wireless session while link is still WIRELESS, so its ERROR can't stop the service.
        // It keeps Android Auto running, and the cable session attaches to it (openAndroidAuto).
        if (ConnectionStateHolder.snapshot.link in setOf(CarLink.WIRELESS, CarLink.COMPUTER)) {
            session?.stop()
            session = null
        }
        ConnectionStateHolder.update { it.copy(link = CarLink.CABLE, wireless = WirelessPhase.IDLE, suggestion = null) }
        Log.i(TAG, "beginSession: ${accessory.manufacturer}/${accessory.model}")
        sniffer?.stop()
        adbProbe?.stop()
        session?.stop()
        lateinit var s: CarSession
        s = CarSession(this, accessory) { reason ->
            handler.post {
                Log.i(TAG, "session ended: $reason")
                // A replaced session's end must not stop the service under the new one.
                if (session !== s) return@post
                session = null
                if (!stopping && isTransportIoFailure(reason) && pendingAccessory != null) {
                    scheduleTransportReconnect()
                } else {
                    stopSelfCleanly()
                }
            }
        }
        session = s
        if (!s.start()) {
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.ERROR, lastError = "openAccessory() returned null") }
            session = null
            // openAccessory() can fail this way for a beat right after a
            // physical USB-C reconnect (uevent port0-partner "add" lands a
            // few hundred ms before the accessory is actually openable) --
            // confirmed live: a reconnect attempt landed here mid-retry
            // sequence and this unconditionally called stopSelfCleanly(),
            // throwing away the remaining retry budget even though the
            // accessory physically came back ~4s later. Route through the
            // same retry path as a transport read/write failure instead of
            // giving up on the first miss.
            if (!stopping && pendingAccessory != null) {
                scheduleTransportReconnect()
            } else {
                stopSelfCleanly()
            }
            return
        }
    }

    override fun onDestroy() {
        locationAllowed = false
        val wasTest = PretendDrive.speed != null
        closeComputer()
        closeCarPhone()
        closeWireless(disconnect = true)
        session?.stop()
        session = null
        ConnectionStateHolder.removeListener(stateListener)
        detachStopRunnable?.let { handler.removeCallbacks(it) }
        detachStopRunnable = null
        runCatching { unregisterReceiver(detachReceiver) }
        runCatching { unregisterReceiver(screenReceiver) }
        sniffer?.stop()
        adbProbe?.stop()
        releaseWakeLock()
        if (hadCar) {
            dev.caraalink.aa.AndroidAutoServer.remindToStop(applicationContext)
            if (wasTest) Parked.driveEnded(applicationContext, placeNow()) else Parked.driveEnded(applicationContext)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Called by the sniffer/transport layer (via ConnectionStateHolder) on
     * link loss. No auto-retry here (holding/retrying the accessory blocked
     * Android's app chooser on the next plug-in) -- just release everything;
     * [detachReceiver] handles the real "give it 30s in case it's a brief
     * reseat" grace period off the actual USB detach event instead.
     */
    // An ERROR left by the last service instance isn't news. Treating it as new stopped a replugged cable's session.
    private var lastPhase: ConnectionPhase? = ConnectionStateHolder.snapshot.phase

    private fun maybeScheduleReconnect(snapshot: ConnectionSnapshot) {
        val previous = lastPhase
        lastPhase = snapshot.phase
        // Wireless runs its own reconnect window; see onWirelessSessionEnded.
        if (!shouldStopOnError(previous, snapshot)) return
        // A cable session's end callback reopens or stops; stopping here left its reopen running unprotected.
        if (session != null) return
        stopSelfCleanly()
    }

    /**
     * Android refuses microphone and location to a service started from the background, so ask for both and
     * then for less. [ACTION_APP_VISIBLE] asks again once the app is on screen.
     */
    private fun startForegroundWithMic() {
        val notification = buildNotification(ConnectionStateHolder.snapshot)
        val micGranted = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        // The microphone type only exists from Android 11; on 10 it's an undeclared type and throws.
        val mic = if (micGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0
        val location = if (hasFineLocation()) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        for (extra in listOf(mic or location, location, mic).filter { it != 0 }.distinct()) {
            try {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or extra)
                locationAllowed = extra and ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION != 0
                phoneLog.log("service started: mic=${extra and mic != 0} location=$locationAllowed")
                return
            } catch (e: SecurityException) {
                Log.w(TAG, "startForeground with types $extra refused", e)
            }
        }
        locationAllowed = false
        phoneLog.log("service started without microphone or location (mic permission=$micGranted)")
        startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
    }

    private fun needsLocationForWifiDirect() = Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2

    private fun hasFineLocation() =
        checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED

    // --- a test with the car simulator on a computer ---

    private var computerLink: ComputerLink? = null
    private val computerWaitsTooLong = Runnable { stopSelfCleanly() }

    private fun beginComputer() {
        startForegroundWithMic()
        if (ConnectionStateHolder.snapshot.link != CarLink.NONE) return // the real car, or already waiting
        stopping = false
        acquireWakeLock()
        val link = ComputerLink(this, DiagnosticLogger(this, "computer"), computerListener)
        try {
            link.open()
        } catch (e: java.io.IOException) {
            Log.w(TAG, "computer: can't open the port", e)
            stopSelfCleanly()
            return
        }
        computerLink = link
        PretendDrive.start(this)
        ConnectionStateHolder.update { it.copy(link = CarLink.COMPUTER, phase = ConnectionPhase.DISCONNECTED, computerCode = link.code) }
        handler.postDelayed(computerWaitsTooLong, COMPUTER_WAIT_MS)
    }

    private val computerListener = object : ComputerLink.Listener {
        override fun onComputer(address: java.net.InetAddress) {
            // The computer connects as soon as it hears OK, so wait here until the ports are open.
            val ready = java.util.concurrent.CountDownLatch(1)
            handler.post {
                if (computerLink != null) {
                    handler.removeCallbacks(computerWaitsTooLong)
                    session?.stop()
                    lateinit var s: CarSession
                    s = CarSession(this@UsbLinkForegroundService, null, computer = address) { handler.post { if (session === s) waitForComputer() } }
                    session = s
                    s.startWireless()
                }
                ready.countDown()
            }
            ready.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }

        override fun onZoom(zoom: Order.Zoom) {
            handler.post { session?.zoom(zoom.x, zoom.y, zoom.bigger) }
        }

        override fun onKey(key: ComputerKey) {
            handler.post { session?.press(key) }
        }

        override fun onUnplug() {
            handler.post { stopSelfCleanly() }
        }

        override fun onComputerGone() {
            handler.post { if (computerLink != null) session?.stop() }
        }

        override fun onTooManyWrongCodes() {
            handler.post { stopSelfCleanly() }
        }
    }

    /** The program on the computer was closed. It can come back with the same code. */
    private fun waitForComputer() {
        session = null
        if (stopping || computerLink == null) return
        PretendDrive.setKmh(0)
        ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.DISCONNECTED) }
        handler.removeCallbacks(computerWaitsTooLong)
        handler.postDelayed(computerWaitsTooLong, COMPUTER_WAIT_MS)
    }

    private fun closeComputer() {
        handler.removeCallbacks(computerWaitsTooLong)
        computerLink?.close()
        computerLink = null
        PretendDrive.stop(this)
        if (ConnectionStateHolder.snapshot.computerCode != null) ConnectionStateHolder.update { it.copy(computerCode = null) }
    }

    /** The desk has no good GPS, so the test saves the phone's last known place as the parking spot. */
    private fun placeNow(): android.location.Location? {
        if (!hasFineLocation()) return null
        val locations = getSystemService(android.location.LocationManager::class.java)
        val place = locations.getProviders(true).mapNotNull { runCatching { locations.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos } ?: return null
        return place.apply { elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos() }
    }

    // --- wireless ---

    /** [patient] is a start from the car's Bluetooth, often well before the driver opens the screen's phone-link page. */
    private fun beginWireless(target: RememberedCar?, patient: Boolean = false) {
        // startForegroundService needs startForeground even when there turns out to be nothing to do.
        startForegroundWithMic()
        if (target == null || ConnectionStateHolder.snapshot.link in setOf(CarLink.CABLE, CarLink.COMPUTER)) {
            wirelessLog.log("start wireless ignored: ${if (target == null) "no car" else "cable session active"}")
            if (session == null) stopSelfCleanly()
            return
        }
        wirelessLog.log("start wireless: looking for '${target.name}' ${target.address}")
        stopping = false
        acquireWakeLock()
        closeWireless(disconnect = false)
        wirelessTarget = target
        wirelessStreamed = false
        ConnectionStateHolder.update {
            it.copy(link = CarLink.WIRELESS, wireless = if (patient) WirelessPhase.RECONNECTING else WirelessPhase.SEARCHING, suggestion = null,
                phase = ConnectionPhase.DISCONNECTED, target = target)
        }
        startWirelessSession()
        wirelessLink = WirelessLink(this, wirelessLog, wirelessListener).also { it.scan() }
        if (patient) {
            // The reconnect window already retries failed attempts until it runs out.
            reconnectUntil = android.os.SystemClock.elapsedRealtime() + PATIENT_WINDOW_MS
            armWirelessTimeout(PATIENT_WINDOW_MS) { endWireless(WirelessPhase.IDLE) }
        } else {
            armWirelessTimeout(SEARCH_TIMEOUT_MS) { endWireless(WirelessPhase.NOT_FOUND) }
        }
    }

    private fun startWirelessSession() {
        session?.stop()
        session = null
        lateinit var s: CarSession
        s = CarSession(this, null, keepAndroidAuto = true) { reason -> handler.post { if (session === s) onWirelessSessionEnded(reason) } }
        session = s
        s.startWireless()
    }

    private val wirelessListener = object : WirelessLink.Listener {
        override fun onPeers(peers: List<NearbyDevice>) {
            val target = wirelessTarget ?: return
            if (connectingTo != null || carHost != null) return
            when (val match = findCar(peers, target)) {
                is CarMatch.Found -> {
                    connectingTo = match.device.address
                    val found = target.copy(name = match.device.name)
                    wirelessTarget = found
                    val reconnecting = reconnectUntil > 0
                    ConnectionStateHolder.update {
                        it.copy(wireless = if (reconnecting) WirelessPhase.RECONNECTING else WirelessPhase.CONNECTING, suggestion = null, target = found)
                    }
                    wirelessLink?.connect(match.device.address)
                    if (!reconnecting) armWirelessTimeout(CONNECT_TIMEOUT_MS) { onAttemptFailed() }
                }
                is CarMatch.SameName -> ConnectionStateHolder.update { it.copy(suggestion = match.device) }
                CarMatch.None -> {}
            }
        }

        override fun onCarReachable(host: String, local: InetAddress?, port: Int?) {
            val address = CarAddress(host, local, port)
            carHost = address
            if (ConnectionStateHolder.snapshot.wireless == WirelessPhase.SEARCHING) {
                ConnectionStateHolder.update { it.copy(wireless = WirelessPhase.CONNECTING) }
                armWirelessTimeout(CONNECT_TIMEOUT_MS) { onAttemptFailed() }
            }
            sendHello(address)
        }

        override fun onGroupLost() {
            carHost = null
            connectingTo = null
            if (stopping || wirelessTarget == null) return
            if (!wirelessStreamed) {
                wirelessLink?.scan()
                return
            }
            if (needsLocationForWifiDirect() && !hasFineLocation()) {
                notifyOpenToReconnect()
                endWireless(WirelessPhase.IDLE)
                return
            }
            wirelessLog.log("link lost -- reconnecting for up to ${RECONNECT_WINDOW_MS / 1000}s")
            reconnectUntil = android.os.SystemClock.elapsedRealtime() + RECONNECT_WINDOW_MS
            ConnectionStateHolder.update { it.copy(wireless = WirelessPhase.RECONNECTING) }
            startWirelessSession()
            wirelessLink?.scan()
            armWirelessTimeout(RECONNECT_WINDOW_MS) { endWireless(WirelessPhase.IDLE) }
        }

        override fun onWifiOff() = endWireless(WirelessPhase.WIFI_OFF)
    }

    /** Our own name first; CarbitLink's only if the car hasn't connected back within 3 s. */
    private fun sendHello(car: CarAddress) {
        val ports = CarHello.portsToTry(car.port)
        Thread({
            val before = SocketTransport.accepted
            for ((label, pkg) in listOf("own" to packageName, "carbitlink" to CarHello.CARBITLINK_PACKAGE)) {
                val answered = CarHello.send(car.host, car.local, pkg, ports)
                val until = android.os.SystemClock.elapsedRealtime() + HELLO_WAIT_MS
                while (SocketTransport.accepted == before && android.os.SystemClock.elapsedRealtime() < until) Thread.sleep(100)
                if (SocketTransport.accepted > before) {
                    wirelessLog.log("hello answered: $label (reply=$answered)")
                    return@Thread
                }
                wirelessLog.log("hello as $label: no connect-back (reply=$answered)")
            }
            handler.post { if (carHost?.host == car.host) onAttemptFailed() }
        }, "car-hello").start()
    }

    /** Gives up, or inside the reconnect window drops the attempt and scans again. */
    private fun onAttemptFailed() {
        val phase = afterFailedAttempt(reconnectUntil, android.os.SystemClock.elapsedRealtime())
        if (phase != null) {
            endWireless(phase)
            return
        }
        wirelessLog.log("attempt failed -- scanning again inside the reconnect window")
        connectingTo = null
        carHost = null
        wirelessLink?.disconnect()
        wirelessLink?.scan()
    }

    private fun onWirelessStreaming() {
        if (carPhoneLink != null) {
            cancelWirelessTimeout()
            carPhoneStreamed = true
            ConnectionStateHolder.update { it.copy(wireless = WirelessPhase.IDLE) }
            return
        }
        val target = wirelessTarget ?: return
        cancelWirelessTimeout()
        reconnectUntil = 0L
        wirelessStreamed = true
        AppSettings.setWirelessCar(this, target)
        ConnectionStateHolder.update { it.copy(wireless = WirelessPhase.IDLE, suggestion = null) }
        wirelessLog.log("streaming to '${target.name}' -- remembered")
    }

    /** The car closed its connections; a group that is still up gets a fresh session and one more hello. */
    private fun onWirelessSessionEnded(reason: String) {
        session = null
        if (stopping || wirelessLink == null) return
        wirelessLog.log("wireless session ended: $reason")
        val host = carHost ?: return
        startWirelessSession()
        sendHello(host)
    }

    private fun endWireless(phase: WirelessPhase) {
        wirelessLog.log("wireless ended: $phase")
        ConnectionStateHolder.update { it.copy(wireless = phase) }
        stopping = true
        stopSelfCleanly()
    }

    private fun closeWireless(disconnect: Boolean) {
        cancelWirelessTimeout()
        wirelessLink?.let {
            if (disconnect) it.disconnect()
            it.close()
        }
        wirelessLink = null
        wirelessTarget = null
        connectingTo = null
        carHost = null
        reconnectUntil = 0L
    }

    private fun armWirelessTimeout(ms: Long, onTimeout: () -> Unit) {
        cancelWirelessTimeout()
        val r = Runnable { wirelessTimeout = null; onTimeout() }
        wirelessTimeout = r
        handler.postDelayed(r, ms)
    }

    private fun cancelWirelessTimeout() {
        wirelessTimeout?.let { handler.removeCallbacks(it) }
        wirelessTimeout = null
    }

    // --- wireless through the spare phone in the car ---

    private var carPhoneLink: OwnPhoneLink? = null
    private var carPhoneStreamed = false
    private var carPhoneSaidBye = false
    /** Played by the simulator, so no parking spot at the end. */
    @Volatile private var carPhoneTest = false

    /** [patient] is a start from the car's Bluetooth: the car phone may still be waking up. */
    private fun beginCarPhone(patient: Boolean) {
        startForegroundWithMic()
        val phone = AppSettings.linkedCarPhone(this)
        if (phone == null || ConnectionStateHolder.snapshot.link in setOf(CarLink.CABLE, CarLink.COMPUTER) || carPhoneLink != null) {
            wirelessLog.log("start through the car phone ignored: linked=${phone != null} link=${ConnectionStateHolder.snapshot.link}")
            if (session == null && carPhoneLink == null) stopSelfCleanly()
            return
        }
        wirelessLog.log("looking for the car phone, patient=$patient")
        stopping = false
        acquireWakeLock()
        closeWireless(disconnect = false)
        carPhoneStreamed = false
        carPhoneSaidBye = false
        carPhoneTest = false
        ConnectionStateHolder.update {
            it.copy(link = CarLink.WIRELESS, wireless = WirelessPhase.SEARCHING, suggestion = null, target = null,
                phase = ConnectionPhase.DISCONNECTED, carPhone = phone.name, carPhoneHealth = null)
        }
        carPhoneLink = OwnPhoneLink(this, phone, wirelessLog::log, carPhoneListener).also { it.start() }
        armWirelessTimeout(if (patient) PATIENT_WINDOW_MS else CAR_PHONE_SEARCH_MS) { endWireless(WirelessPhase.NOT_FOUND) }
    }

    private val carPhoneListener = object : OwnPhoneLink.Listener {
        override fun onCarPhone(address: InetAddress) {
            cancelWirelessTimeout()
            carPhoneSaidBye = false
            stopCarPhoneSession()
            lateinit var s: CarSession
            s = CarSession(this@UsbLinkForegroundService, null, keepAndroidAuto = true, carPhone = address) { reason ->
                handler.post { if (session === s) { session = null; wirelessLog.log("session through the car phone ended: $reason") } }
            }
            session = s
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.DISCONNECTED, wireless = WirelessPhase.CONNECTING) }
            s.startWireless()
            // The ports are open now, so the car phone may let the car in.
            carPhoneLink?.ready()
        }

        override fun onCarOff() {
            stopCarPhoneSession()
            ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.DISCONNECTED, wireless = WirelessPhase.CONNECTING) }
        }

        override fun onTest() { carPhoneTest = true }

        override fun onBye() {
            carPhoneSaidBye = true
            waitForCarPhone()
        }

        override fun onLost() = waitForCarPhone()
        override fun onHealth(health: CarPhoneHealth) = ConnectionStateHolder.update { it.copy(carPhoneHealth = health) }
        override fun onWifi(isOn: Boolean) { if (!isOn) endWireless(WirelessPhase.WIFI_OFF) }
    }

    /** The picture is gone for now. An unplugged car phone means the end of the drive, so that waits only as long as the cable does. */
    private fun waitForCarPhone() {
        stopCarPhoneSession()
        ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.DISCONNECTED, wireless = WirelessPhase.RECONNECTING, carPhoneHealth = null) }
        val wait = when {
            carPhoneSaidBye -> CAR_PHONE_BYE_MS
            carPhoneStreamed -> RECONNECT_WINDOW_MS
            else -> CAR_PHONE_SEARCH_MS
        }
        armWirelessTimeout(wait) { endWireless(if (carPhoneStreamed) WirelessPhase.IDLE else WirelessPhase.NOT_FOUND) }
    }

    private fun stopCarPhoneSession() {
        val old = session
        session = null
        old?.stop()
    }

    private fun closeCarPhone() {
        val link = carPhoneLink ?: return
        carPhoneLink = null
        cancelWirelessTimeout()
        link.close(forget = AppSettings.linkedCarPhone(this) == null)
        ConnectionStateHolder.update { it.copy(carPhone = null, carPhoneHealth = null) }
    }

    private fun notifyOpenToReconnect() {
        val name = wirelessTarget?.name ?: return
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(getString(R.string.app_name))
            .setSubText(getString(R.string.made_by))
            .setContentText(getString(R.string.wireless_open_to_reconnect, name))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(OPEN_TO_RECONNECT_ID, n) }
    }

    /** Transport-level read/write failure, as opposed to a clean close or a real unplug. */
    private fun isTransportIoFailure(reason: String): Boolean =
        reason.contains("read failed", ignoreCase = true) || reason.contains("write failed", ignoreCase = true) ||
            reason.startsWith("watchdog")

    private fun scheduleTransportReconnect() {
        val accessory = pendingAccessory ?: return
        val qd = accessory.manufacturer == QdTransport.MANUFACTURER
        // QDLink keeps trying while plugged in; an unplug still stops the service through detachReceiver.
        if (!qd && transportReconnectAttempts >= MAX_TRANSPORT_RECONNECT_ATTEMPTS) {
            Log.w(TAG, "scheduleTransportReconnect: giving up after $transportReconnectAttempts attempts")
            stopSelfCleanly()
            return
        }
        transportReconnectAttempts++
        val delayMs = if (qd) QD_RECONNECT_DELAYS_MS[minOf(transportReconnectAttempts, QD_RECONNECT_DELAYS_MS.size) - 1]
            else TRANSPORT_RECONNECT_BASE_DELAY_MS * (1L shl (transportReconnectAttempts - 1))
        Log.i(TAG, "scheduleTransportReconnect: attempt $transportReconnectAttempts in ${delayMs}ms")
        val runnable = Runnable {
            transportReconnectRunnable = null
            if (!stopping) beginSession(accessory)
        }
        transportReconnectRunnable = runnable
        handler.postDelayed(runnable, delayMs)
    }

    private var cleaningUp = false

    private fun stopSelfCleanly() {
        // A session stopped in here reports ERROR, which reaches maybeScheduleReconnect and calls back in.
        if (cleaningUp) return
        cleaningUp = true
        try {
            cleanUp()
        } finally {
            cleaningUp = false
        }
    }

    private fun cleanUp() {
        transportReconnectRunnable?.let { handler.removeCallbacks(it) }
        transportReconnectRunnable = null
        closeCarPhone()
        closeWireless(disconnect = true)
        session?.stop()
        session = null
        // Wireless sessions leave Android Auto running for a handover; the service ending is the last owner.
        dev.caraalink.aa.AaSessionProbe.active?.stop()
        // Searching phases end with the service; NOT_FOUND, FAILED and WIFI_OFF stay for Home.
        ConnectionStateHolder.update {
            val active = it.wireless == WirelessPhase.SEARCHING || it.wireless == WirelessPhase.CONNECTING || it.wireless == WirelessPhase.RECONNECTING
            it.copy(link = CarLink.NONE, wireless = if (active) WirelessPhase.IDLE else it.wireless)
        }
        sniffer?.stop()
        adbProbe?.stop()
        adbProbe = null
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "caraalink:usb-link").apply {
            setReferenceCounted(false)
            acquire(/* no timeout — released explicitly on stop/destroy */)
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.fgs_channel), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun updateNotification(snapshot: ConnectionSnapshot) {
        maybeScheduleReconnect(snapshot)
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(snapshot))
    }

    private fun buildNotification(snapshot: ConnectionSnapshot): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this, 0,
            Intent(this, UsbLinkForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

        // Drivers see this on every drive, so plain words; the raw error stays in the logs.
        val carName = wirelessTarget?.name ?: snapshot.carName ?: getString(R.string.your_car)
        val statusText = when {
            snapshot.link == CarLink.COMPUTER -> getString(if (snapshot.phase == ConnectionPhase.STREAMING) R.string.computer_on_title else R.string.computer_waiting)
            snapshot.link == CarLink.WIRELESS && snapshot.wireless == WirelessPhase.RECONNECTING ->
                getString(R.string.fgs_reconnecting_wireless, carName)
            snapshot.link == CarLink.WIRELESS && snapshot.phase == ConnectionPhase.STREAMING ->
                getString(R.string.fgs_connected_wireless, carName)
            else -> cableStatus(snapshot)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(getString(R.string.app_name))
            .setSubText(getString(R.string.made_by))
            .setContentText(statusText)
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.fgs_stop), stopIntent)
            .build()
    }

    private fun cableStatus(snapshot: ConnectionSnapshot): String = when (snapshot.phase) {
        ConnectionPhase.STREAMING -> getString(R.string.fgs_connected)
        ConnectionPhase.ERROR -> getString(R.string.fgs_problem)
        ConnectionPhase.SNIFFING -> "Diagnostic sniffer running (${snapshot.bytesRead} bytes)"
        else -> getString(R.string.fgs_connecting)
    }

    companion object {
        private const val TAG = "UsbLinkForegroundService"
        private const val CHANNEL_ID = "usb_link"
        private const val NOTIFICATION_ID = 1
        private const val MAX_TRANSPORT_RECONNECT_ATTEMPTS = 4
        private const val TRANSPORT_RECONNECT_BASE_DELAY_MS = 2_000L
        /** QDLink ignores a cable session within 6 s of the last one (Shams-eldin's Emgrand Auto, from QDLink's code). */
        private val QD_RECONNECT_DELAYS_MS = longArrayOf(6_000, 6_000, 10_000, 30_000, 60_000)
        private const val OPEN_TO_RECONNECT_ID = 4
        private const val SEARCH_TIMEOUT_MS = 30_000L
        private const val CONNECT_TIMEOUT_MS = 30_000L
        private const val RECONNECT_WINDOW_MS = 120_000L
        private const val HELLO_WAIT_MS = 3_000L
        private const val PATIENT_WINDOW_MS = 180_000L

        /** True while Android lets this service read GPS; a start from the background can't, until the app is opened. */
        @Volatile
        var locationAllowed = false
            private set

        const val ACTION_APP_VISIBLE = "dev.caraalink.service.action.APP_VISIBLE"
        const val EXTRA_PATIENT = "patient"

        const val ACTION_START_SNIFFER = "dev.caraalink.service.action.START_SNIFFER"
        const val ACTION_START_ADB_PROBE = "dev.caraalink.service.action.START_ADB_PROBE"
        const val ACTION_START_COMPUTER = "dev.caraalink.service.action.START_COMPUTER"
        private const val COMPUTER_WAIT_MS = 15 * 60_000L
        const val ACTION_START_CAR_PHONE = "dev.caraalink.service.action.START_CAR_PHONE"
        /** Joining the car phone's Wi-Fi can take two tries of 15 s. */
        private const val CAR_PHONE_SEARCH_MS = 45_000L
        private const val CAR_PHONE_BYE_MS = 30_000L
        const val ACTION_STOP = "dev.caraalink.service.action.STOP"
        const val ACTION_START_SESSION = "dev.caraalink.service.action.START_SESSION"
        /** A session that just failed stops the service; a leftover ERROR seen by a later update must not. */
        internal fun shouldStopOnError(previous: ConnectionPhase?, snapshot: ConnectionSnapshot): Boolean =
            snapshot.phase == ConnectionPhase.ERROR && previous != ConnectionPhase.ERROR &&
                snapshot.link != CarLink.WIRELESS && snapshot.link != CarLink.COMPUTER

        /** Null keeps trying: inside the mid-drive window a failed attempt goes back to scanning. */
        internal fun afterFailedAttempt(reconnectUntil: Long, now: Long): WirelessPhase? =
            if (now < reconnectUntil) null else WirelessPhase.FAILED

        const val ACTION_START_WIRELESS = "dev.caraalink.service.action.START_WIRELESS"
        const val EXTRA_CAR_ADDRESS = "car_address"
        const val EXTRA_CAR_NAME = "car_name"
    }
}
