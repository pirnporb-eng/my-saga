package dev.caraalink.carphone

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.hardware.usb.UsbAccessory
import android.hardware.usb.UsbManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.widget.Toast
import androidx.core.app.NotificationCompat
import dev.caraalink.MainActivity
import dev.caraalink.R
import dev.caraalink.carphone.CarPhoneSnapshot.Step
import dev.caraalink.computer.ComputerKey
import dev.caraalink.computer.ComputerLink
import dev.caraalink.computer.Order
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionStateHolder
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.link.AdbTransport
import dev.caraalink.link.CarTransport
import dev.caraalink.link.SocketTransport
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.usb.UsbAccessoryConnection
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Runs on the spare phone that stays plugged into the car. It opens the phones' own Wi-Fi, waits for the driver's
 * phone, and then passes the car's USB on to it. The car's side opens only once the driver's phone is ready,
 * because the car gives up on a phone that doesn't answer.
 */
class CarPhoneService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val logger by lazy { DiagnosticLogger(this, "car-phone") }
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifi: PhoneWifi? = null
    private var server: LinkServer? = null
    private var isPairing = false

    private var talk: LinkTalk? = null
    private var ownIsReady = false
    private var accessory: UsbAccessory? = null
    /** A test at home: the computer with the car simulator, once it typed the code. */
    private var computer: InetAddress? = null
    private var computerLink: ComputerLink? = null
    private val hasCar get() = accessory != null || computer != null
    private var usb: CarTransport? = null
    private var relay: UsbRelay? = null
    @Volatile private var delayMs: Int? = null
    private var usbSince = 0L
    private var failures = 0
    private var health: CarPhoneHealth? = null
    private var warnedHot = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.carphone_channel), NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel(HOT_CHANNEL, getString(R.string.carphone_hot_channel), NotificationManager.IMPORTANCE_HIGH))
        val filter = IntentFilter(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(detached, filter, RECEIVER_NOT_EXPORTED) else registerReceiver(detached, filter)
        registerReceiver(battery, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            finish("stopped by the user")
            return START_NOT_STICKY
        }
        try {
            startForeground(NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } catch (e: SecurityException) {
            logger.log("can't start: $e")
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PAIR -> startPairing()
            ACTION_TEST -> startTest()
            ACTION_PLUGGED -> {
                @Suppress("DEPRECATION")
                plugged(intent.getParcelableExtra(UsbManager.EXTRA_ACCESSORY))
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        closeAll("service ends")
        runCatching { unregisterReceiver(detached) }
        runCatching { unregisterReceiver(battery) }
        wakeLock?.let { if (it.isHeld) it.release() }
        if (CarPhoneState.now.value.step != Step.PAIRED) CarPhoneState.now.value = CarPhoneSnapshot()
        super.onDestroy()
    }

    // --- linking for the first time ---

    private fun startPairing() {
        if (accessory != null) return
        closeAll("linking")
        endOrdinaryTest()
        isPairing = true
        val code = LinkKeys.randomCode()
        val gives = LinkedPhone.create("")
        val name = AppSettings.phoneName(this)
        server = LinkServer(
            LinkServer.Pairing(
                code, gives,
                onLinked = { theirs -> main.post { paired(gives.copy(name = theirs)) } },
                onTooManyWrong = { main.post { if (isPairing) { logger.log("too many wrong codes"); startPairing() } } },
            ),
            null, name, logger::log, {},
        )
        if (!openServer()) return
        show { CarPhoneSnapshot(Step.PAIRING, code) }
        startWifi(PhoneWifi.PAIR_NETWORK, PhoneWifi.PAIR_PASSWORD)
        main.postDelayed(pairingTooLong, PAIRING_MS)
    }

    private val pairingTooLong = Runnable { finish("nobody typed the code") }

    private fun paired(phone: LinkedPhone) {
        logger.log("linked with ${phone.name}")
        AppSettings.setCarPhoneFor(this, phone)
        show { CarPhoneSnapshot(Step.PAIRED) }
        finish("linked")
    }

    // --- a drive ---

    private fun plugged(new: UsbAccessory?) {
        val phone = AppSettings.carPhoneFor(this)
        if (new == null || phone == null) {
            finish("nothing to do: accessory=${new != null} linked=${phone != null}")
            return
        }
        logger.log("plugged into ${new.manufacturer}/${new.model}")
        main.removeCallbacks(unpluggedForGood)
        if (isPairing || computerLink != null) closeAll("the car was plugged in")
        closeUsb("plugged in again")
        accessory = new
        failures = 0
        if (wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mysaga:car-phone").apply { setReferenceCounted(false); acquire() }
        }
        if (server == null && !waitForOwnPhone(phone)) return
        show { CarPhoneSnapshot(if (talk == null) Step.WAITING else Step.LINKED) }
        // After a short pull of the cable the driver's phone is still here. It starts fresh and says when it is ready.
        ownIsReady = false
        talk?.say("AGAIN")
    }

    private fun waitForOwnPhone(phone: LinkedPhone): Boolean {
        server = LinkServer(null, phone.key, "", logger::log) { socket -> main.post { arrived(socket) } }
        if (!openServer()) return false
        startWifi(phone.network, phone.password)
        return true
    }

    // --- a test at home, with the car simulator instead of the USB ---

    /** The test for a phone on its own uses the same port. Left running, it kept this one from starting. */
    private fun endOrdinaryTest(): Boolean {
        if (ConnectionStateHolder.snapshot.link != CarLink.COMPUTER) return false
        logger.log("ending the ordinary computer test first")
        startService(Intent(this, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_STOP))
        return true
    }

    private fun startTest(triesLeft: Int = 10) {
        val phone = AppSettings.carPhoneFor(this)
        if (accessory != null || computerLink != null) return
        if (phone == null) {
            finish("a test needs a linked phone")
            return
        }
        closeAll("a test starts")
        if (endOrdinaryTest() && triesLeft > 0) {
            main.postDelayed({ startTest(triesLeft - 1) }, 200) // its port is free in a moment
            return
        }
        val link = ComputerLink(this, logger, simulator)
        try {
            link.open()
        } catch (e: IOException) {
            finish("can't open the test: ${e.message}")
            Toast.makeText(this, R.string.carphone_test_failed, Toast.LENGTH_LONG).show()
            return
        }
        computerLink = link
        if (!waitForOwnPhone(phone)) return
        show { CarPhoneSnapshot(Step.WAITING, link.code, isTest = true) }
    }

    private val simulator = object : ComputerLink.Listener {
        override fun onComputer(address: InetAddress) {
            // The computer connects as soon as it hears OK, so wait here until the ports are open.
            val open = java.util.concurrent.CountDownLatch(1)
            main.post {
                if (computerLink != null) {
                    computer = address
                    failures = 0
                    closeUsb("the computer came again")
                    openUsb()
                }
                open.countDown()
            }
            open.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }

        override fun onComputerGone() {
            main.post {
                if (computerLink == null) return@post
                logger.log("the computer is gone")
                computer = null
                closeUsb("the computer is gone")
                ownIsReady = false
                talk?.say("CAR OFF")
                talk?.say("AGAIN")
                show { it.copy(step = if (talk != null) Step.LINKED else Step.WAITING) }
            }
        }

        override fun onUnplug() { main.post { if (computerLink != null) finish("the test ended on the computer") } }
        override fun onTooManyWrongCodes() { main.post { if (computerLink != null) finish("too many wrong codes") } }
        // The mouse wheel, keys and pretend speed belong to the test with one phone.
        override fun onZoom(zoom: Order.Zoom) = Unit
        override fun onKey(key: ComputerKey) = Unit
    }

    private fun openServer(): Boolean = try {
        server!!.open()
        true
    } catch (e: IOException) {
        finish("can't listen: ${e.message}")
        false
    }

    private fun startWifi(network: String, password: String) {
        wifi = PhoneWifi(this, network, password, opens = true, logger::log, object : PhoneWifi.Listener {
            override fun onUp(host: InetAddress, local: InetAddress?) = Unit // the server is listening already
            override fun onDown() { talk?.close("Wi-Fi is gone") }
            override fun onWifi(isOn: Boolean) = show { it.copy(wifiOff = !isOn) }
        }).also { it.start() }
    }

    private fun arrived(socket: Socket) {
        if (accessory == null && computerLink == null) {
            runCatching { socket.close() }
            return
        }
        logger.log("the driver's phone is here: ${socket.inetAddress.hostAddress}")
        val old = talk
        val new = LinkTalk(socket, talking)
        talk = new
        ownIsReady = false
        delayMs = null
        old?.close("it came again")
        closeUsb("a new link")
        failures = 0
        new.start()
        sendHealth()
        show { it.copy(step = Step.LINKED, delayMs = null) }
    }

    private val talking = object : LinkTalk.Listener {
        override fun onLine(talk: LinkTalk, words: List<String>) {
            main.post {
                if (talk !== this@CarPhoneService.talk) return@post
                when (words[0]) {
                    "READY" -> { ownIsReady = true; openUsb() }
                    "FORGET" -> {
                        AppSettings.setCarPhoneFor(this@CarPhoneService, null)
                        finish("the driver's phone ended the link")
                    }
                }
            }
        }

        override fun onClosed(talk: LinkTalk, reason: String) {
            main.post {
                logger.log("link closed: $reason")
                if (talk !== this@CarPhoneService.talk) return@post
                this@CarPhoneService.talk = null
                ownIsReady = false
                closeUsb("the driver's phone is gone")
                if (hasCar || computerLink != null) show { it.copy(step = Step.WAITING, delayMs = null) }
            }
        }

        override fun onDelay(talk: LinkTalk, averageMs: Int, worstMs: Int) {
            val relay = relay
            logger.log("Wi-Fi there and back: average $averageMs ms, worst $worstMs ms | ${relay?.picturesAhead ?: 0} ahead | to the car ${(relay?.toCar?.getAndSet(0) ?: 0) / 1024} KB, to the phone ${relay?.toPhone?.getAndSet(0) ?: 0} B")
            main.post { if (talk === this@CarPhoneService.talk) delayMs = averageMs }
            main.post { if (talk === this@CarPhoneService.talk) show { it.copy(delayMs = averageMs) } }
        }
    }

    private fun openUsb() {
        val talk = talk ?: return
        if (!hasCar || !ownIsReady || usb != null) return
        val relay = UsbRelay(logger::log, { delayMs }) { port -> connectTo(talk, port) }
        this.relay = relay
        lateinit var new: CarTransport
        val ended = { reason: String ->
            main.post {
                if (usb !== new) return@post
                usb = null
                usbFailed(reason)
            }
            Unit
        }
        val computer = computer
        val start: () -> Unit
        if (computer != null) {
            new = SocketTransport(logger, relay::handlerFor, computer, onClosed = ended).also { start = it::start }
        } else {
            val cable = UsbAccessoryConnection.open(this, accessory!!)
            if (cable == null) {
                usbFailed("the car's USB didn't open")
                return
            }
            new = AdbTransport(cable, logger, relay::handlerFor, ended).also { start = it::start }
        }
        usb = new
        usbSince = SystemClock.elapsedRealtime()
        logger.log("passing the car on to ${talk.remote.hostAddress}")
        talk.say(if (computer != null) "CAR TEST" else "CAR ON")
        start()
        show { it.copy(step = Step.WORKING) }
    }

    private fun connectTo(talk: LinkTalk, port: Int): Socket {
        val socket = Socket()
        try {
            socket.receiveBufferSize = UsbRelay.BUFFER // only counts before connecting
            socket.tcpNoDelay = true
            socket.bind(InetSocketAddress(talk.local, 0))
            socket.connect(InetSocketAddress(talk.remote, port), 3_000)
            return socket
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
    }

    /** The cable is still in, so it tries again, slower each time. The driver's phone starts fresh for each try. */
    private fun usbFailed(reason: String) {
        logger.log("USB ended: $reason")
        if (!hasCar) return
        if (SystemClock.elapsedRealtime() - usbSince > 20_000) failures = 0
        failures++
        ownIsReady = false
        talk?.say("CAR OFF")
        if (failures > MOST_FAILURES) {
            logger.log("giving up until the cable is plugged in again")
            show { it.copy(step = Step.CAR_TROUBLE) }
            return
        }
        show { it.copy(step = if (talk != null) Step.LINKED else Step.WAITING) }
        val wait = (1_000L shl failures).coerceAtMost(15_000)
        main.postDelayed({ if (hasCar) talk?.say("AGAIN") }, wait)
    }

    private fun closeUsb(reason: String) {
        val old = usb ?: return
        usb = null
        old.stop(reason)
    }

    private val detached = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (accessory == null) return
            logger.log("unplugged from the car")
            accessory = null
            closeUsb("unplugged")
            talk?.say("BYE")
            main.postDelayed(unpluggedForGood, UNPLUGGED_MS)
        }
    }

    private val unpluggedForGood = Runnable { finish("unplugged for ${UNPLUGGED_MS / 1000} s") }

    // --- battery and heat ---

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val new = CarPhoneHealth(
                intent.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / scale,
                intent.getIntExtra(BatteryManager.EXTRA_STATUS, 0).let { it == BatteryManager.BATTERY_STATUS_CHARGING || it == BatteryManager.BATTERY_STATUS_FULL },
                intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10,
            )
            if (new == health) return
            health = new
            sendHealth()
            if (new.isHot && !warnedHot) warnHot(new.celsius)
            // A few degrees lower first, so that it doesn't warn again and again.
            if (new.celsius <= CarPhoneHealth.HOT_CELSIUS - 3) warnedHot = false
        }
    }

    private fun sendHealth() {
        health?.let { talk?.say("INFO ${it.battery} ${if (it.charging) 1 else 0} ${it.celsius}") }
    }

    private fun warnHot(celsius: Int) {
        warnedHot = true
        logger.log("hot: $celsius C")
        val note = NotificationCompat.Builder(this, HOT_CHANNEL).setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(getString(R.string.carphone_hot_title)).setContentText(getString(R.string.carphone_hot_body, celsius))
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
        runCatching { getSystemService(NotificationManager::class.java).notify(HOT_NOTIFICATION, note) }
    }

    // --- the end ---

    private fun closeAll(reason: String) {
        isPairing = false
        main.removeCallbacksAndMessages(null)
        accessory = null
        computer = null
        computerLink?.close()
        computerLink = null
        ownIsReady = false
        val oldTalk = talk
        talk = null
        closeUsb(reason)
        oldTalk?.closeAfterSending(reason)
        server?.close()
        server = null
        wifi?.close()
        wifi = null
    }

    private fun finish(reason: String) {
        logger.log("finished: $reason")
        closeAll(reason)
        if (CarPhoneState.now.value.step != Step.PAIRED) show { CarPhoneSnapshot() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun show(change: (CarPhoneSnapshot) -> CarPhoneSnapshot) {
        val before = CarPhoneState.now.value
        val after = change(before)
        CarPhoneState.now.value = after
        if (after.step != before.step) runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification()) }
    }

    private fun notification() = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stat_bridge)
        .setContentTitle(getString(R.string.app_name))
        .setContentText(getString(when (CarPhoneState.now.value.step) {
            Step.WORKING -> R.string.carphone_working_title
            Step.PAIRING -> R.string.carphone_code_note
            Step.CAR_TROUBLE -> R.string.carphone_trouble_title
            else -> R.string.carphone_waiting_title
        }))
        .setOngoing(true)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        .addAction(0, getString(R.string.fgs_stop), PendingIntent.getService(this, 1, Intent(this, CarPhoneService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE))
        .build()

    companion object {
        const val ACTION_PAIR = "dev.caraalink.carphone.PAIR"
        const val ACTION_TEST = "dev.caraalink.carphone.TEST"
        const val ACTION_PLUGGED = "dev.caraalink.carphone.PLUGGED"
        const val ACTION_STOP = "dev.caraalink.carphone.STOP"
        private const val CHANNEL = "car_phone"
        private const val HOT_CHANNEL = "car_phone_hot"
        private const val NOTIFICATION = 20
        private const val HOT_NOTIFICATION = 21
        private const val PAIRING_MS = 5 * 60_000L
        private const val UNPLUGGED_MS = 30_000L
        private const val MOST_FAILURES = 6

        fun tell(context: Context, action: String) = Intent(context, CarPhoneService::class.java).setAction(action)
    }
}
