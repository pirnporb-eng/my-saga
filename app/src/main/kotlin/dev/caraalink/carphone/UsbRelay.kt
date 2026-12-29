package dev.caraalink.carphone

import dev.caraalink.link.AdbTransport
import dev.caraalink.link.MirrorStream
import dev.caraalink.link.SocketTransport
import java.io.IOException
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * The car phone's whole job: each connection that the car opens over USB becomes a connection to the driver's own
 * phone. The bytes go through unread, except that [PictureQueue] asks for pictures ahead of the car. [AdbTransport] answers the car by itself, so the car never waits for Wi-Fi
 * before it can send the next piece.
 */
class UsbRelay(
    private val log: (String) -> Unit,
    /** Milliseconds to the driver's phone and back, or null while it isn't known. */
    private val delayMs: () -> Int? = { null },
    private val connect: (port: Int) -> Socket,
) {
    /** How many pictures are asked for ahead, for the log. */
    @Volatile var picturesAhead = 0
        private set
    val toCar = AtomicLong()
    val toPhone = AtomicLong()

    fun handlerFor(service: String): AdbTransport.StreamHandler? {
        val port = service.removePrefix("tcp:").toIntOrNull()?.takeIf { it in SocketTransport.PORTS } ?: return null
        return Channel(port)
    }

    private inner class Channel(private val port: Int) : AdbTransport.StreamHandler {
        private val pipes = ConcurrentHashMap<Int, Pipe>()

        override fun onOpen(stream: MirrorStream) {
            pipes[stream.localId] = Pipe(port, stream).also { it.start() }
        }

        override fun onData(stream: MirrorStream, data: ByteArray) {
            pipes[stream.localId]?.fromCar?.offer(data)
        }

        override fun onClose(stream: MirrorStream) {
            pipes.remove(stream.localId)?.stop()
        }
    }

    private inner class Pipe(private val port: Int, private val stream: MirrorStream) {
        val fromCar = LinkedBlockingQueue<ByteArray>()
        @Volatile private var socket: Socket? = null
        @Volatile private var stopped = false
        private var up: Thread? = null
        @Volatile private var pictures: PictureQueue? = null

        fun start() {
            up = thread(name = "UsbRelay-up-$port", isDaemon = true) { sendUp() }
        }

        fun stop() {
            stopped = true
            up?.interrupt()
            runCatching { socket?.close() }
        }

        private fun sendUp() {
            urgent()
            try {
                val socket = connect(port)
                this.socket = socket
                if (stopped) return
                val out = socket.getOutputStream()
                val send = { data: ByteArray -> out.write(data); toPhone.addAndGet(data.size.toLong()); Unit }
                val pictures = if (port == PICTURES) PictureQueue(send, ::sendToCar, delayMs) else null
                this.pictures = pictures
                thread(name = "UsbRelay-down-$port", isDaemon = true) { sendDown(socket) }
                while (!stopped) {
                    if (pictures == null) {
                        send(fromCar.take())
                    } else {
                        fromCar.poll(20, TimeUnit.MILLISECONDS)?.let(pictures::onCar)
                        pictures.tick()
                        picturesAhead = pictures.ahead
                    }
                }
            } catch (_: InterruptedException) {
            } catch (e: IOException) {
                if (!stopped) log("tcp:$port to the phone: ${e.message}")
                closeCarSide()
            } finally {
                if (stopped) runCatching { socket?.close() }
            }
        }

        private fun sendDown(socket: Socket) {
            urgent()
            val buffer = ByteArray(64 * 1024)
            try {
                val input = socket.getInputStream()
                val pictures = pictures
                while (!stopped) {
                    // Don't collect pictures here. While the car is busy they wait in the own phone, which then skips old ones.
                    // Pictures that were asked for are few enough, and the car is waiting for them.
                    while (!stopped && pictures?.isAsking != true && isCarBusy()) Thread.sleep(1)
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (pictures == null) sendToCar(buffer.copyOf(count)) else pictures.onPhone(buffer, count)
                }
            } catch (e: IOException) {
                if (!stopped) log("tcp:$port from the phone: ${e.message}")
            }
            closeCarSide()
        }

        private fun sendToCar(data: ByteArray) {
            stream.write(data)
            toCar.addAndGet(data.size.toLong())
        }

        private fun isCarBusy() = (stream as? AdbTransport.Stream)?.hasBacklog ?: (stream.backlogAgeMs() > 0)

        private fun closeCarSide() {
            if (stopped) return
            // What the phone sent just before it closed still has to reach the car.
            var tries = 0
            while (isCarBusy() && tries++ < 200) Thread.sleep(2)
            when (stream) {
                is AdbTransport.Stream -> stream.close()
                is SocketTransport.SocketStream -> stream.close()
            }
        }
    }

    private fun urgent() = android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)

    companion object {
        /**
         * What may be on its way can no longer be skipped, so not more than needed. But at 90 ms there and back,
         * 64 KB let only 6 Mbit/s through; this lets 23 through.
         */
        const val BUFFER = 256 * 1024
        private const val PICTURES = 10920
    }
}
