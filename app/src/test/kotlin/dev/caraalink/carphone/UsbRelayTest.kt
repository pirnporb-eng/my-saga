package dev.caraalink.carphone

import android.content.ContextWrapper
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.link.AdbTransport
import dev.caraalink.link.MirrorStream
import dev.caraalink.link.SocketTransport
import dev.caraalink.usb.CarWire
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.random.Random

/** A pretend car on one end, the driver's own phone on the other, and the real car phone code in between. */
class UsbRelayTest {
    private val logger = DiagnosticLogger(object : ContextWrapper(null) {
        private val dir = java.nio.file.Files.createTempDirectory("relay").toFile()
        override fun getFilesDir() = dir
        override fun getExternalFilesDir(type: String?) = dir
    }, "test")
    private val here = InetAddress.getByName("127.0.0.1")
    private val ownAddress = InetAddress.getByName("127.0.0.2")
    private lateinit var own: SocketTransport
    private lateinit var usb: AdbTransport
    private lateinit var car: PretendCar
    private val opened = LinkedBlockingQueue<Pair<String, MirrorStream>>()
    private val received = ConcurrentHashMap<String, ByteArrayOutputStream>()
    private val closed = LinkedBlockingQueue<String>()

    @Before
    fun connect() {
        own = SocketTransport(logger, { service ->
            object : AdbTransport.StreamHandler {
                override fun onOpen(stream: MirrorStream) { opened += service to stream }
                override fun onData(stream: MirrorStream, data: ByteArray) { received.getOrPut(service) { ByteArrayOutputStream() }.write(data) }
                override fun onClose(stream: MirrorStream) { closed += service }
            }
        }, here, true, ownAddress) {}
        own.start()
        val cable = ServerSocket(0, 1, here).use { s -> val a = Socket(here, s.localPort); a to s.accept() }
        car = PretendCar(cable.first)
        val relay = UsbRelay({}) { port ->
            Socket().apply { receiveBufferSize = UsbRelay.BUFFER; tcpNoDelay = true; connect(java.net.InetSocketAddress(ownAddress, port), 2_000) }
        }
        usb = AdbTransport(object : CarWire {
            override val input = cable.second.getInputStream()
            override val output = cable.second.getOutputStream()
            override fun close() = cable.second.close()
        }, logger, relay::handlerFor) {}
        usb.start()
        car.start()
    }

    @After
    fun disconnect() {
        usb.stop()
        own.stop()
    }

    private fun waitFor(what: String, ms: Long = 5_000, isTrue: () -> Boolean) {
        val until = System.currentTimeMillis() + ms
        while (!isTrue()) { assertTrue("waited for: $what", System.currentTimeMillis() < until); Thread.sleep(5) }
    }

    private fun open(service: String): Pair<Int, MirrorStream> {
        val id = car.open(service)
        val (name, stream) = opened.poll(5, TimeUnit.SECONDS)!!
        assertEquals(service, name)
        return id to stream
    }

    @Test
    fun everyByteArrivesInOrderOnAllThreeConnections() {
        val streams = listOf("tcp:10922", "tcp:10921", "tcp:10920").map { it to open(it) }
        val up = streams.associate { it.first to Random(it.second.first).nextBytes(20_000) }
        val down = streams.associate { it.first to Random(it.second.first + 50).nextBytes(700_000) }
        for ((name, s) in streams) thread {
            up[name]!!.toList().chunked(777).forEach { car.write(s.first, it.toByteArray()) }
        }
        for ((name, s) in streams) down[name]!!.toList().chunked(50_000).forEach { s.second.write(it.toByteArray()) }
        for ((name, s) in streams) {
            waitFor("$name to the phone") { received[name]?.size() == 20_000 }
            assertArrayEquals(up[name], received[name]!!.toByteArray())
            waitFor("$name to the car") { car.got(s.first).size == 700_000 }
            assertArrayEquals(down[name], car.got(s.first))
        }
    }

    @Test
    fun aBusyCarMakesPicturesWaitInTheOwnPhone() {
        val (id, stream) = open("tcp:10920")
        car.busy = true
        val picture = ByteArray(25_000)
        repeat(200) { stream.write(picture) } // 5 MB
        waitFor("the own phone to notice") { stream.backlogAgeMs() > 300 }
        val before = car.got(id).size
        stream.clearBacklog() // what the own phone does before a fresh picture
        car.busy = false
        Thread.sleep(1_000)
        val late = car.got(id).size - before
        // Computers have larger hidden buffers than the 64 KB asked for, but most must not have left.
        assertTrue("$late bytes of old pictures still came", late < 1_500_000)
    }

    @Test
    fun oneClosedConnectionDoesNotEndTheOthers() {
        val (control, _) = open("tcp:10922")
        val (second, secondStream) = open("tcp:10922")
        car.close(control)
        assertEquals("tcp:10922", closed.poll(5, TimeUnit.SECONDS))
        secondStream.write(byteArrayOf(1, 2, 3))
        waitFor("the other one still works") { car.got(second).size == 3 }
        assertTrue(!secondStream.closed)
    }

    @Test
    fun theCarHearsWhenTheOwnPhoneIsGone() {
        val (id, stream) = open("tcp:10920")
        stream.write(ByteArray(9_000))
        waitFor("the last bytes") { car.got(id).size == 9_000 }
        own.stop()
        waitFor("the close") { id in car.closedByPhone }
    }

    @Test
    fun otherPortsAreRefused() {
        val id = car.open("tcp:22")
        waitFor("the refusal") { id in car.closedByPhone }
    }

    @Test
    fun theSimulatorOnAComputerGoesThroughToo() {
        val relay = UsbRelay({}) { port -> Socket(ownAddress, port) }
        var ended = ""
        val carSide = SocketTransport(logger, relay::handlerFor, here, listenOn = here) { ended = it }
        carSide.start()
        val computer = Socket(here, 10_920)
        val (name, stream) = opened.poll(5, TimeUnit.SECONDS)!!
        assertEquals("tcp:10920", name)
        val picture = Random(1).nextBytes(400_000)
        stream.write(picture)
        val got = ByteArray(picture.size).also { DataInputStream(computer.getInputStream()).readFully(it) }
        assertArrayEquals(picture, got)
        computer.getOutputStream().write(ByteArray(500) { it.toByte() })
        waitFor("the touch") { received[name]?.size() == 500 }
        // The own phone closing reaches the computer as an end.
        own.stop()
        assertEquals(-1, computer.getInputStream().read())
        assertEquals("", ended)
        carSide.stop("done")
        assertEquals("done", ended)
    }

    /** Passes everything on [ms] later, like slow Wi-Fi: late, but not narrow. */
    private fun late(from: Socket, to: Socket, ms: Long) {
        val line = LinkedBlockingQueue<Pair<Long, ByteArray>>()
        thread(isDaemon = true) {
            runCatching {
                val buffer = ByteArray(65_536)
                while (true) { val n = from.getInputStream().read(buffer); if (n < 0) break; line += System.nanoTime() + ms * 1_000_000 to buffer.copyOf(n) }
            }
            line += 0L to ByteArray(0)
        }
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val (due, bytes) = line.take()
                    if (bytes.isEmpty()) break
                    (due - System.nanoTime()).let { if (it > 0) TimeUnit.NANOSECONDS.sleep(it) }
                    to.getOutputStream().write(bytes)
                }
            }
            runCatching { to.close() }
        }
    }

    @Test
    fun slowWifiStillGivesManyPictures() {
        val wifi = ServerSocket(0, 1, here)
        thread(isDaemon = true) {
            val near = wifi.accept().apply { tcpNoDelay = true }
            val far = Socket(ownAddress, 10_920).apply { tcpNoDelay = true }
            late(near, far, 45); late(far, near, 45)
        }
        val relay = UsbRelay({}, { 90 }) { Socket(here, wifi.localPort).apply { tcpNoDelay = true } }
        val carSide = SocketTransport(logger, relay::handlerFor, here, listenOn = here) {}
        carSide.start()
        val computer = Socket(here, 10_920).apply { tcpNoDelay = true }
        val input = DataInputStream(computer.getInputStream())
        val question = ByteArray(8).also { it[0] = 0x72 }
        computer.getOutputStream().write(question)
        val (name, stream) = opened.poll(5, TimeUnit.SECONDS)!!
        val until = System.currentTimeMillis() + 5_000
        // The driver's phone: one picture for each question, at most 60 a second.
        thread(isDaemon = true) {
            var made = 0
            while (System.currentTimeMillis() < until) {
                if ((received[name]?.size() ?: 0) / 8 > made) {
                    val body = ByteArray(12_000) { 7 }
                    ByteBuffer.wrap(body).putInt(1).putInt(0x41000000).putInt(made++)
                    stream.write(dev.caraalink.link.MirrorDataChannel.frame(body))
                }
                Thread.sleep(16)
            }
        }
        var got = 0
        while (System.currentTimeMillis() < until - 200) {
            val body = ByteArray(Integer.reverseBytes(input.readInt())).also(input::readFully)
            if (body.isNotEmpty()) assertEquals(got++, ByteBuffer.wrap(body).getInt(8))
            Thread.sleep(16)
            computer.getOutputStream().write(question)
        }
        carSide.stop("done")
        println("over real connections: $got pictures in 4.8 s")
        assertTrue("$got pictures", got > 120) // asking one by one gives at most 48
    }

    /** The car's side of the ADB framing: just enough to open, send, confirm and close. */
    private class PretendCar(private val socket: Socket) {
        private class Message(val cmd: Int, val a: Int, val b: Int, val body: ByteArray)
        private val phoneIds = ConcurrentHashMap<Int, Int>()
        private val data = ConcurrentHashMap<Int, ByteArrayOutputStream>()
        private val okays = ConcurrentHashMap<Int, LinkedBlockingQueue<Unit>>()
        val closedByPhone: MutableSet<Int> = ConcurrentHashMap.newKeySet()
        private val ready = LinkedBlockingQueue<Unit>()
        private var next = 100
        @Volatile var busy = false

        fun got(id: Int): ByteArray = data[id]?.let { synchronized(it) { it.toByteArray() } } ?: ByteArray(0)

        fun start() {
            thread(isDaemon = true) {
                runCatching {
                    val input = DataInputStream(socket.getInputStream())
                    input.readFully(ByteArray(24))
                    send(AdbTransport.CMD_CNXN, 0x01000001, 65_536, "host::".toByteArray())
                    while (true) handle(read(input))
                }
            }
            ready.poll(5, TimeUnit.SECONDS)!!
        }

        private fun handle(m: Message) {
            when (m.cmd) {
                AdbTransport.CMD_CNXN -> ready += Unit
                AdbTransport.CMD_OKAY -> { phoneIds[m.b] = m.a; okays[m.b]!! += Unit }
                AdbTransport.CMD_WRTE -> {
                    data[m.b]!!.let { synchronized(it) { it.write(m.body) } }
                    while (busy) Thread.sleep(5)
                    send(AdbTransport.CMD_OKAY, m.b, m.a, ByteArray(0))
                }
                AdbTransport.CMD_CLSE -> closedByPhone += m.b
            }
        }

        fun open(service: String): Int {
            val id = next++
            data[id] = ByteArrayOutputStream()
            okays[id] = LinkedBlockingQueue()
            send(AdbTransport.CMD_OPEN, id, 0, "$service\u0000".toByteArray())
            okays[id]!!.poll(500, TimeUnit.MILLISECONDS)
            return id
        }

        fun write(id: Int, bytes: ByteArray) {
            send(AdbTransport.CMD_WRTE, id, phoneIds[id]!!, bytes)
            okays[id]!!.poll(5, TimeUnit.SECONDS)!!
        }

        fun close(id: Int) = send(AdbTransport.CMD_CLSE, id, phoneIds[id]!!, ByteArray(0))

        @Synchronized
        private fun send(cmd: Int, a: Int, b: Int, body: ByteArray) {
            val head = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN).putInt(cmd).putInt(a).putInt(b).putInt(body.size)
                .putInt(body.sumOf { it.toInt() and 0xFF }).putInt(cmd xor -1).array()
            socket.getOutputStream().write(head + body)
        }

        private fun read(input: DataInputStream): Message {
            val head = ByteArray(24).also(input::readFully)
            val b = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
            return Message(b.getInt(0), b.getInt(4), b.getInt(8), ByteArray(b.getInt(12)).also(input::readFully))
        }
    }
}
