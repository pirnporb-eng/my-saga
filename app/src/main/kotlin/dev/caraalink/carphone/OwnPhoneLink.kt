package dev.caraalink.carphone

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import kotlin.concurrent.thread

/**
 * The driver's own phone looking for the car phone: joins its Wi-Fi, proves itself, and keeps the talk going.
 * It tries until [close]; how long is worth it is up to the owner. All calls and callbacks are on the main thread.
 */
class OwnPhoneLink(
    context: Context,
    private val phone: LinkedPhone,
    private val log: (String) -> Unit,
    private val listener: Listener,
) {
    interface Listener {
        /** Open the car's ports, then call [ready]. Also comes again after the car's USB failed. */
        fun onCarPhone(address: InetAddress)
        fun onCarOff()
        /** The car is only the simulator on a computer. */
        fun onTest()
        /** The car phone was unplugged: the drive is most likely over. */
        fun onBye()
        fun onLost()
        fun onHealth(health: CarPhoneHealth)
        fun onWifi(isOn: Boolean)
    }

    private val main = Handler(Looper.getMainLooper())
    private var talk: LinkTalk? = null
    private var closed = false
    private var place: Pair<InetAddress, InetAddress?>? = null
    private var calling = false

    private val wifi = PhoneWifi(context, phone.network, phone.password, opens = false, log, object : PhoneWifi.Listener {
        override fun onUp(host: InetAddress, local: InetAddress?) {
            place = host to local
            call()
        }

        override fun onDown() {
            place = null
            talk?.close("Wi-Fi is gone")
        }

        override fun onWifi(isOn: Boolean) = listener.onWifi(isOn)
    })

    fun start() = wifi.start()

    fun ready() { talk?.say("READY") }

    /** With [forget] the car phone forgets this phone too, if it is here to hear it. */
    fun close(forget: Boolean = false) {
        if (closed) return
        closed = true
        main.removeCallbacksAndMessages(null)
        val old = talk
        talk = null
        if (forget && old != null) {
            old.say("FORGET")
            old.closeAfterSending("forgotten here")
            main.postDelayed({ wifi.close() }, 500) // the line still has to arrive
        } else {
            old?.close("closed here")
            wifi.close()
        }
    }

    private fun call() {
        val (host, local) = place ?: return
        if (closed || calling || talk != null) return
        calling = true
        thread(name = "OwnPhoneLink-call", isDaemon = true) {
            val result = runCatching { LinkClient.drive(host, local, phone.key) }
            main.post {
                calling = false
                result.onSuccess(::linked).onFailure {
                    log("the car phone didn't answer: ${it.message}")
                    if (!closed) main.postDelayed(::call, 1_000)
                }
            }
        }
    }

    private fun linked(socket: Socket) {
        if (closed || place == null) {
            runCatching { socket.close() }
            return
        }
        log("linked with the car phone")
        val new = LinkTalk(socket, talking)
        talk = new
        new.start()
        listener.onCarPhone(new.remote)
    }

    private val talking = object : LinkTalk.Listener {
        override fun onLine(talk: LinkTalk, words: List<String>) {
            main.post {
                if (closed || talk !== this@OwnPhoneLink.talk) return@post
                when (words[0]) {
                    "CAR" -> { log("car: ${words.getOrNull(1)}"); when (words.getOrNull(1)) { "OFF" -> listener.onCarOff(); "TEST" -> listener.onTest() } }
                    "AGAIN" -> listener.onCarPhone(talk.remote)
                    "BYE" -> listener.onBye()
                    "INFO" -> CarPhoneHealth.read(words)?.let(listener::onHealth)
                }
            }
        }

        override fun onClosed(talk: LinkTalk, reason: String) {
            main.post {
                log("link closed: $reason")
                if (closed || talk !== this@OwnPhoneLink.talk) return@post
                this@OwnPhoneLink.talk = null
                listener.onLost()
                main.postDelayed(::call, 500)
            }
        }

        override fun onDelay(talk: LinkTalk, averageMs: Int, worstMs: Int) = log("Wi-Fi there and back: average $averageMs ms, worst $worstMs ms")
    }
}

/** Types the code in for the driver: joins the car phone's linking network and stores what it gives. Main thread. */
class OwnPhonePairing(
    private val context: Context,
    private val code: String,
    private val myName: String,
    private val log: (String) -> Unit,
    private val store: (LinkedPhone) -> Unit,
    private val onDone: (Result) -> Unit,
) {
    enum class Result { LINKED, WRONG_CODE, NOT_FOUND, WIFI_OFF }

    private val main = Handler(Looper.getMainLooper())
    private var over = false
    private var tries = 0
    private val wifi = PhoneWifi(context, PhoneWifi.PAIR_NETWORK, PhoneWifi.PAIR_PASSWORD, opens = false, log, object : PhoneWifi.Listener {
        override fun onUp(host: InetAddress, local: InetAddress?) = ask(host, local)
        override fun onDown() = Unit
        override fun onWifi(isOn: Boolean) { if (!isOn) end(Result.WIFI_OFF) }
    })

    fun start() {
        main.postDelayed({ end(Result.NOT_FOUND) }, 60_000)
        wifi.start()
    }

    fun cancel() {
        if (over) return
        over = true
        main.removeCallbacksAndMessages(null)
        wifi.close()
    }

    private fun end(result: Result) {
        if (over) return
        cancel()
        onDone(result)
    }

    private fun ask(host: InetAddress, local: InetAddress?) {
        if (over) return
        thread(name = "OwnPhonePairing", isDaemon = true) {
            val result = runCatching { LinkClient.pair(host, local, code, myName, store = store) }
            main.post {
                val problem = result.exceptionOrNull()
                when {
                    problem == null -> end(Result.LINKED)
                    problem is LinkClient.WrongCode -> end(Result.WRONG_CODE)
                    problem is IOException && ++tries < 5 -> { log("linking: ${problem.message}"); main.postDelayed({ ask(host, local) }, 1_000) }
                    else -> { log("linking failed: $problem"); end(Result.NOT_FOUND) }
                }
            }
        }
    }
}
