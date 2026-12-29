package dev.caraalink.carphone

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import dev.caraalink.wireless.WirelessLink
import java.net.InetAddress

/**
 * The phones' own Wi-Fi, made with Wi-Fi Direct: the car phone opens a network with a fixed name and password, the
 * driver's phone joins it. No router, no hotspot, and the driver's phone keeps its mobile data. Main thread only.
 * It keeps trying until [close].
 */
@SuppressLint("MissingPermission") // every caller checks NEARBY_PERMISSION first
class PhoneWifi(
    private val context: Context,
    private val network: String,
    private val password: String,
    private val opens: Boolean,
    private val log: (String) -> Unit,
    private val listener: Listener,
) {
    interface Listener {
        /** The network is there. [host] is the car phone's address, [local] our own. */
        fun onUp(host: InetAddress, local: InetAddress?)
        fun onDown()
        fun onWifi(isOn: Boolean)
    }

    private val main = Handler(Looper.getMainLooper())
    private val manager: WifiP2pManager? = context.getSystemService(WifiP2pManager::class.java)
    private val channel = manager?.initialize(context, Looper.getMainLooper(), null)
    private var closed = false
    private var isUp = false
    private var isOn = true
    /** 5 GHz first: faster, and away from the car's Bluetooth. Every second try lets the phone choose. */
    private var tries = 0
    private val wifi = context.applicationContext.getSystemService(WifiManager::class.java)
    /** Without them the Wi-Fi chip naps between two packets, and each nap makes the picture later. */
    @Suppress("DEPRECATION") // the only one that also counts while the screen is off, before Android 14
    private val awake = listOf(WifiManager.WIFI_MODE_FULL_LOW_LATENCY, WifiManager.WIFI_MODE_FULL_HIGH_PERF)
        .mapNotNull { mode -> runCatching { wifi?.createWifiLock(mode, "mysaga:phones-$mode")?.apply { setReferenceCounted(false) } }.getOrNull() }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            if (closed) return
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val now = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    if (now == isOn) return
                    isOn = now
                    log("Wi-Fi Direct is ${if (now) "on" else "off"}")
                    listener.onWifi(now)
                    if (now) again(0) else down()
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> look()
            }
        }
    }

    private val attempt = Runnable { attempt() }
    private var waits = 0
    private val tooLong = Runnable { tooLong() }

    private fun tooLong() {
        manager!!.requestGroupInfo(channel) { group ->
            if (closed || isUp) return@requestGroupInfo
            if (group?.networkName == network && group.isGroupOwner == opens && waits++ < 2) {
                // It exists and only waits for its address. Breaking it down now would start the wait again.
                look()
                main.postDelayed(tooLong, WAIT_MS)
                return@requestGroupInfo
            }
            log("no network after ${WAIT_MS / 1000} s -- trying again")
            manager.cancelConnect(channel, null)
            manager.removeGroup(channel, null)
            again(1_000)
        }
    }

    fun start() {
        if (manager == null || channel == null) {
            log("this phone has no Wi-Fi Direct")
            listener.onWifi(false)
            return
        }
        val filter = IntentFilter(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION).apply { addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION) }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        else context.registerReceiver(receiver, filter)
        awake.forEach { lock -> runCatching { lock.acquire() } }
        attempt()
    }

    fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(attempt)
        main.removeCallbacks(tooLong)
        runCatching { context.unregisterReceiver(receiver) }
        awake.forEach { lock -> runCatching { if (lock.isHeld) lock.release() } }
        val manager = manager ?: return
        val channel = channel ?: return
        manager.cancelConnect(channel, null)
        // The channel must stay open until the phone has answered, or the network stays behind.
        val shut = object : WifiP2pManager.ActionListener {
            override fun onSuccess() { runCatching { channel.close() } }
            override fun onFailure(reason: Int) { runCatching { channel.close() } }
        }
        manager.removeGroup(channel, shut)
    }

    private fun again(delayMs: Long) {
        main.removeCallbacks(attempt)
        main.removeCallbacks(tooLong)
        if (!closed && isOn) main.postDelayed(attempt, delayMs)
    }

    private fun attempt() {
        if (closed || isUp || !isOn) return
        manager!!.requestGroupInfo(channel) { group ->
            when {
                closed || isUp -> Unit
                group == null -> make()
                // Left from the last drive, or from before the app was restarted.
                group.networkName == network && group.isGroupOwner == opens -> look()
                else -> {
                    log("closing another Wi-Fi Direct network first")
                    manager.removeGroup(channel, null)
                    again(1_000)
                }
            }
        }
    }

    private var homeRefused = false

    /**
     * On another channel than the home Wi-Fi, the phone has to jump between the two all the time. In the car there is
     * usually no other Wi-Fi. 2.4 GHz is left alone: the phone has a second radio for that one.
     */
    @Suppress("DEPRECATION")
    private fun homeFrequency(): Int? = runCatching { wifi?.connectionInfo?.frequency }.getOrNull()?.takeIf { it > 0 }

    private fun homeChannel(): Int? = homeFrequency()?.takeIf { it in 5_000..5_900 }

    private fun make() {
        val home = homeChannel()?.takeIf { opens && tries == 0 && !homeRefused }
        val band = if (home == null && tries++ % 2 == 0 && opens) WifiP2pConfig.GROUP_OWNER_BAND_5GHZ else WifiP2pConfig.GROUP_OWNER_BAND_AUTO
        if (home != null) homeRefused = true // only one try
        val config = try {
            WifiP2pConfig.Builder().setNetworkName(network).setPassphrase(password)
                .apply { if (home != null) setGroupOperatingFrequency(home) else setGroupOperatingBand(band) }.build()
        } catch (e: IllegalArgumentException) {
            log("bad network settings: ${e.message}")
            return
        }
        val answer = object : WifiP2pManager.ActionListener {
            override fun onSuccess() = log(if (opens) "opening the network, ${if (home != null) "on the home Wi-Fi's $home MHz" else "band $band"}" else "joining the network")
            override fun onFailure(reason: Int) {
                log("${if (opens) "opening" else "joining"} failed: reason $reason, ${if (home != null) "$home MHz" else "band $band"}")
                again(if (home != null) 300 else 2_000)
            }
        }
        main.removeCallbacks(tooLong)
        waits = 0
        main.postDelayed(tooLong, WAIT_MS)
        if (opens) manager!!.createGroup(channel!!, config, answer) else manager!!.connect(channel, config, answer)
    }

    private fun look() {
        if (closed) return
        manager!!.requestConnectionInfo(channel) { info: WifiP2pInfo? ->
            if (closed) return@requestConnectionInfo
            val host = info?.groupOwnerAddress
            if (info == null || !info.groupFormed || host == null || info.isGroupOwner != opens) {
                down()
                return@requestConnectionInfo
            }
            if (isUp) return@requestConnectionInfo
            manager.requestGroupInfo(channel) { group: WifiP2pGroup? -> if (!closed && !isUp && group?.networkName == network) up(host, group) }
        }
    }

    private fun up(host: InetAddress, group: WifiP2pGroup) {
        isUp = true
        main.removeCallbacks(tooLong)
        main.removeCallbacks(attempt)
        log("network is up on ${group.frequency} MHz, ${group.`interface`}, home Wi-Fi: ${homeFrequency()?.let { "$it MHz" } ?: "none"}")
        listener.onUp(host, if (opens) host else WirelessLink.p2pAddress())
    }

    private fun down() {
        if (!isUp) return
        isUp = false
        log("network is gone")
        listener.onDown()
        again(1_000)
    }

    companion object {
        private const val WAIT_MS = 15_000L
        /** Only for the minute of linking. Its password is no secret: the code on the screen decides. */
        const val PAIR_NETWORK = "DIRECT-MS-MySaga-Link"
        const val PAIR_PASSWORD = "mysaga-link-phones"
    }
}
