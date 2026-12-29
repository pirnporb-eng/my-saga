package dev.caraalink.computer

import android.content.Context
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.concurrent.thread

/** What the car simulator can say, one line each. The program is in the simulator folder of the project. */
/** The keys of the computer that do something. */
enum class ComputerKey { HOME, BACK, PLAY, NEXT, PREVIOUS }

sealed interface Order {
    data class Code(val code: String) : Order
    data class Speed(val kmh: Int) : Order
    /** The mouse wheel at a place on the car screen, both from 0 to 1. */
    data class Zoom(val x: Float, val y: Float, val bigger: Float) : Order
    data class Key(val key: ComputerKey) : Order
    data object Unplug : Order

    companion object {
        fun read(line: String): Order? {
            val words = line.trim().split(' ')
            return when (words[0]) {
                "CODE" -> words.getOrNull(1)?.let(::Code)
                "SPEED" -> words.getOrNull(1)?.toIntOrNull()?.let(::Speed)
                "ZOOM" -> words.drop(1).mapNotNull(String::toFloatOrNull).takeIf { it.size == 3 && it.all(Float::isFinite) }
                    ?.let { (x, y, bigger) -> Zoom(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), bigger.coerceIn(0.2f, 5f)) }
                "KEY" -> ComputerKey.entries.find { it.name == words.getOrNull(1) }?.let(::Key)
                "UNPLUG" -> Unplug
                else -> null
            }
        }
    }
}

/**
 * Waits for the car simulator on the driver's own computer. Only a computer on the same network that knows the code
 * gets in, and after a few wrong codes the test ends.
 */
class ComputerLink(private val context: Context, private val logger: DiagnosticLogger, private val listener: Listener) {
    interface Listener {
        /** The code was right. The car's own ports must be open when this returns. */
        fun onComputer(address: InetAddress)
        fun onZoom(zoom: Order.Zoom)
        fun onKey(key: ComputerKey)
        fun onUnplug()
        fun onComputerGone()
        fun onTooManyWrongCodes()
    }

    val code = String.format(java.util.Locale.ROOT, "%04d", SecureRandom().nextInt(10_000))
    private var server: ServerSocket? = null
    private var wrong = 0
    @Volatile private var closed = false
    @Volatile private var current: Socket? = null

    @Throws(IOException::class)
    fun open() {
        server = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) }
        thread(name = "ComputerLink", isDaemon = true) {
            while (!closed) {
                val socket = try { server!!.accept() } catch (e: IOException) { break }
                if (isNearby(socket.inetAddress)) thread(name = "ComputerLink-read", isDaemon = true) { talk(socket) }
                else runCatching { socket.close() }
            }
        }
    }

    fun close() {
        closed = true
        runCatching { server?.close() }
        runCatching { current?.close() }
    }

    private fun talk(socket: Socket) {
        var isIn = false
        try {
            socket.soTimeout = CODE_WAIT_MS
            val out = socket.getOutputStream()
            fun say(words: String) = out.write("$words\n".toByteArray())
            say("MYSAGA 1")
            val lines = socket.getInputStream().bufferedReader()
            while (!closed) {
                val line = readShortLine(lines) ?: break
                when (val order = Order.read(line)) {
                    is Order.Code -> if (!isIn) {
                        if (!isRight(order.code)) {
                            say("NO")
                            break
                        }
                        synchronized(this) { current?.close(); current = socket }
                        isIn = true
                        socket.soTimeout = SILENCE_MS
                        listener.onComputer(socket.inetAddress)
                        val (width, height) = AppSettings.lastCarScreen(context) ?: Triple(0, 0, 0)
                        say("OK $width $height")
                    }
                    is Order.Speed -> if (isIn) PretendDrive.setKmh(order.kmh)
                    is Order.Zoom -> if (isIn) listener.onZoom(order)
                    is Order.Key -> if (isIn) listener.onKey(order.key)
                    Order.Unplug -> if (isIn) { listener.onUnplug(); break }
                    null -> Unit // also the "still here" lines
                }
            }
        } catch (e: IOException) {
            logger.log("computer: ${e.message}")
        } finally {
            runCatching { socket.close() }
            if (isIn && current === socket && !closed) listener.onComputerGone()
        }
    }

    /** A stranger could send a line without an end, so a long one is refused. */
    private fun readShortLine(from: java.io.Reader): String? {
        val line = StringBuilder()
        while (true) {
            val next = from.read()
            if (next < 0) return null
            if (next == '\n'.code) return line.toString()
            if (line.length >= 100) return null
            line.append(next.toChar())
        }
    }

    @Synchronized
    private fun isRight(typed: String): Boolean {
        if (wrong >= MOST_WRONG) return false
        if (MessageDigest.isEqual(typed.toByteArray(), code.toByteArray())) return true
        if (++wrong >= MOST_WRONG) listener.onTooManyWrongCodes()
        return false
    }

    companion object {
        const val PORT = 10923
        private const val MOST_WRONG = 5
        private const val CODE_WAIT_MS = 120_000
        private const val SILENCE_MS = 10_000

        /** Only the home network, never the internet. */
        internal fun isNearby(address: InetAddress) =
            address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress

        /** The phone's address on the Wi-Fi, for when the computer can't find it by itself. */
        fun phoneAddress(): String? {
            val home = { name: String -> name.startsWith("wlan") || name.startsWith("swlan") || name.startsWith("ap") }
            return runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList())
                .sortedByDescending { home(it.name) } // Wi-Fi and the hotspot before mobile data
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        }
    }
}
