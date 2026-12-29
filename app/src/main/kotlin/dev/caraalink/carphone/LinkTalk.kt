package dev.caraalink.carphone

import java.io.IOException
import java.io.InputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** One line, or null at the end. A stranger could send a line without an end, so a long one is refused. */
internal fun InputStream.shortLine(): String? {
    val line = StringBuilder()
    while (true) {
        val next = read()
        if (next < 0) return null
        if (next == '\n'.code) return line.toString()
        if (line.length >= 2_000) throw IOException("line too long")
        line.append(next.toChar())
    }
}

internal fun Socket.say(line: String) = getOutputStream().write("$line\n".toByteArray(Charsets.ISO_8859_1))

/** How the car phone is doing, for the driver's own phone. */
data class CarPhoneHealth(val battery: Int, val charging: Boolean, val celsius: Int) {
    val isHot get() = celsius >= HOT_CELSIUS

    companion object {
        /** Samsung says a Galaxy is for use up to 35 degrees around it. A battery of 45 is well past comfortable. */
        const val HOT_CELSIUS = 45

        fun read(words: List<String>): CarPhoneHealth? = if (words.size != 4) null else runCatching {
            CarPhoneHealth(words[1].toInt().coerceIn(0, 100), words[2] == "1", words[3].toInt())
        }.getOrNull()
    }
}

/**
 * The line between the two phones that says what is going on. The pictures and touches have their own connections.
 * It beats once a second and closes itself after [SILENCE_MS] without an answer.
 */
class LinkTalk(private val socket: Socket, private val listener: Listener) {
    interface Listener {
        fun onLine(talk: LinkTalk, words: List<String>)
        /** Once, whoever closed it. */
        fun onClosed(talk: LinkTalk, reason: String)
        /** About every five seconds: the average and the worst time there and back. */
        fun onDelay(talk: LinkTalk, averageMs: Int, worstMs: Int) {}
    }

    val remote: InetAddress = socket.inetAddress
    val local: InetAddress = socket.localAddress
    private val closed = AtomicBoolean(false)
    private val sender = Executors.newSingleThreadExecutor { Thread(it, "LinkTalk-send").apply { isDaemon = true } }

    fun start() {
        socket.soTimeout = SILENCE_MS
        socket.tcpNoDelay = true
        thread(name = "LinkTalk-read", isDaemon = true) { read() }
        thread(name = "LinkTalk-awake", isDaemon = true) { keepAwake() }
        thread(name = "LinkTalk-beat", isDaemon = true) {
            while (!closed.get()) {
                say("PING ${System.nanoTime()}")
                Thread.sleep(BEAT_MS)
            }
        }
    }

    /**
     * Wi-Fi naps between packets, and one that arrives during a nap waits for the next wake-up, up to 100 ms or more.
     * A tiny packet every few milliseconds leaves no time to nap. Nobody reads them.
     */
    private fun keepAwake() {
        val line = runCatching { DatagramSocket(InetSocketAddress(local, PORT)) }.recoverCatching { DatagramSocket() }.getOrNull() ?: return
        line.use {
            val nothing = DatagramPacket(ByteArray(1), 1, remote, PORT)
            while (!closed.get()) {
                runCatching { line.send(nothing) } // the Wi-Fi may be away for a moment
                Thread.sleep(AWAKE_MS)
            }
        }
    }

    /** Safe on the main thread. */
    fun say(line: String) {
        if (closed.get()) return
        runCatching {
            sender.execute {
                try { socket.say(line) } catch (e: IOException) { close("can't send: ${e.message}") }
            }
        }
    }

    /** Lets lines that are already waiting go out first. */
    fun closeAfterSending(reason: String) {
        runCatching { sender.execute { close(reason) } }
    }

    fun close(reason: String) {
        if (!closed.compareAndSet(false, true)) return
        runCatching { socket.close() }
        sender.shutdown()
        listener.onClosed(this, reason)
    }

    private fun read() {
        var count = 0
        var sum = 0L
        var worst = 0L
        try {
            val input = socket.getInputStream().buffered()
            while (!closed.get()) {
                val words = (input.shortLine() ?: break).split(' ')
                when (words[0]) {
                    "PING" -> say("PONG ${words.getOrNull(1)}")
                    "PONG" -> {
                        val ms = (System.nanoTime() - (words.getOrNull(1)?.toLongOrNull() ?: continue)) / 1_000_000
                        count++; sum += ms; worst = maxOf(worst, ms)
                        if (count == 5) {
                            listener.onDelay(this, (sum / count).toInt(), worst.toInt())
                            count = 0; sum = 0; worst = 0
                        }
                    }
                    else -> listener.onLine(this, words)
                }
            }
            close("the other phone closed it")
        } catch (e: IOException) {
            close("silent or gone: ${e.message}")
        }
    }

    companion object {
        const val PORT = 10924
        private const val BEAT_MS = 1_000L
        private const val AWAKE_MS = 10L
        private const val SILENCE_MS = 5_000
    }
}

private const val HELLO = "MYSAGA-LINK 1"
private const val ANSWER_MS = 5_000

/** The car phone's side: waits for the driver's own phone and lets only that one in. */
class LinkServer(
    /** Set while linking for the first time: the code on the screen and what the other phone will remember. */
    private val pairing: Pairing?,
    private val key: String?,
    private val myName: String,
    private val log: (String) -> Unit,
    private val onSocket: (Socket) -> Unit,
) {
    class Pairing(val code: String, val gives: LinkedPhone, val onLinked: (theirName: String) -> Unit, val onTooManyWrong: () -> Unit)

    private var server: ServerSocket? = null
    @Volatile private var closed = false
    private var wrong = 0
    val port get() = server?.localPort ?: 0

    @Throws(IOException::class)
    fun open(port: Int = LinkTalk.PORT) {
        val server = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
        this.server = server
        thread(name = "LinkServer", isDaemon = true) {
            while (!closed) {
                val socket = try { server.accept() } catch (e: IOException) { break }
                thread(name = "LinkServer-hello", isDaemon = true) { greet(socket) }
            }
        }
    }

    fun close() {
        closed = true
        runCatching { server?.close() }
    }

    private fun greet(socket: Socket) {
        var isIn = false
        try {
            if (!socket.inetAddress.isSiteLocalAddress && !socket.inetAddress.isLoopbackAddress) return
            socket.soTimeout = ANSWER_MS
            isIn = if (pairing != null) pair(socket, pairing) else welcome(socket, LinkKeys.decode(key ?: return))
        } catch (e: Exception) {
            log("hello failed: $e")
        } finally {
            if (!isIn) runCatching { socket.close() }
        }
    }

    private fun welcome(socket: Socket, key: ByteArray): Boolean {
        val nonce = LinkKeys.encode(LinkKeys.randomBytes(16))
        socket.say("$HELLO DRIVE $nonce")
        val words = socket.getInputStream().shortLine()?.split(' ') ?: return false
        if (words.size != 3 || words[0] != "HELLO" || !LinkKeys.same(words[2], LinkKeys.proof(key, "own", nonce, words[1]))) {
            log("refused a phone that isn't linked")
            return false
        }
        socket.say("OK ${LinkKeys.proof(key, "car", nonce, words[1])}")
        onSocket(socket)
        return true
    }

    private fun pair(socket: Socket, pairing: Pairing): Boolean {
        val mine = LinkKeys.newPair()
        socket.say("$HELLO PAIR ${LinkKeys.encode(mine.public.encoded)}")
        val words = socket.getInputStream().shortLine()?.split(' ') ?: return false
        if (words.size != 4 || words[0] != "PAIR") return false
        val theirs = LinkKeys.decode(words[1])
        val shared = LinkKeys.shared(mine, theirs, mine.public.encoded, theirs)
        synchronized(this) {
            if (wrong >= MOST_WRONG) return false
            if (!LinkKeys.same(words[2], LinkKeys.proof(shared, "code", pairing.code))) {
                socket.say("NO")
                if (++wrong >= MOST_WRONG) pairing.onTooManyWrong()
                return false
            }
        }
        val theirName = LinkKeys.open(shared, words[3])
        socket.say("LINKED ${LinkKeys.seal(shared, pairing.gives.copy(name = myName).toJson())}")
        // The other phone says it has stored it. Otherwise only one of them would remember the link.
        if (socket.getInputStream().shortLine() != "THANKS") return false
        pairing.onLinked(theirName)
        return false // nothing more to say on this one
    }

    companion object { private const val MOST_WRONG = 5 }
}

/** The driver's own phone's side of [LinkServer]. Both calls block. */
object LinkClient {
    class WrongCode : IOException("wrong code")

    private fun connect(host: InetAddress, local: InetAddress?, port: Int): Socket {
        val socket = Socket()
        try {
            if (local != null) socket.bind(InetSocketAddress(local, 0))
            socket.connect(InetSocketAddress(host, port), 3_000)
            socket.soTimeout = ANSWER_MS
            return socket
        } catch (e: IOException) {
            runCatching { socket.close() }
            throw e
        }
    }

    private fun Socket.hello(mode: String): String {
        val line = getInputStream().shortLine() ?: throw IOException("no hello")
        if (!line.startsWith("$HELLO $mode ")) throw IOException("the other phone isn't ready for this")
        return line.substringAfterLast(' ')
    }

    /** Proves both ways that this is the linked pair. */
    fun drive(host: InetAddress, local: InetAddress?, key: String, port: Int = LinkTalk.PORT): Socket {
        val socket = connect(host, local, port)
        try {
            val secret = LinkKeys.decode(key)
            val theirs = socket.hello("DRIVE")
            val mine = LinkKeys.encode(LinkKeys.randomBytes(16))
            socket.say("HELLO $mine ${LinkKeys.proof(secret, "own", theirs, mine)}")
            val answer = socket.getInputStream().shortLine()?.split(' ') ?: throw IOException("refused")
            if (answer.size != 2 || answer[0] != "OK" || !LinkKeys.same(answer[1], LinkKeys.proof(secret, "car", theirs, mine))) throw IOException("not our car phone")
            return socket
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw if (e is IOException) e else IOException(e)
        }
    }

    /** [store] runs before the car phone hears that it worked. */
    fun pair(host: InetAddress, local: InetAddress?, code: String, myName: String, port: Int = LinkTalk.PORT, store: (LinkedPhone) -> Unit): LinkedPhone {
        connect(host, local, port).use { socket ->
            val theirs = LinkKeys.decode(socket.hello("PAIR"))
            val mine = LinkKeys.newPair()
            val shared = LinkKeys.shared(mine, theirs, theirs, mine.public.encoded)
            socket.say("PAIR ${LinkKeys.encode(mine.public.encoded)} ${LinkKeys.proof(shared, "code", code)} ${LinkKeys.seal(shared, myName)}")
            val answer = socket.getInputStream().shortLine()?.split(' ') ?: throw IOException("no answer")
            if (answer[0] == "NO") throw WrongCode()
            if (answer[0] != "LINKED" || answer.size != 2) throw IOException("strange answer")
            val phone = LinkedPhone.fromJson(LinkKeys.open(shared, answer[1])) ?: throw IOException("strange answer")
            store(phone)
            socket.say("THANKS")
            return phone
        }
    }
}
