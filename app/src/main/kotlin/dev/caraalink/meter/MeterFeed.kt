package dev.caraalink.meter

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import java.io.IOException
import java.util.UUID

/**
 * Keeps [latest] up to date in the background. Screens just read [latest] whenever they draw.
 *
 * It runs only while someone needs it (the car session, or the meter page on the phone).
 */
object MeterFeed {
    @Volatile var latest = MeterData()
        private set

    private val users = mutableSetOf<Any>()
    private var worker: Worker? = null

    @Synchronized
    fun start(context: Context, user: Any) {
        users += user
        if (worker == null) worker = Worker(context.applicationContext).also { it.start() }
    }

    @Synchronized
    fun stop(user: Any) {
        users -= user
        if (users.isEmpty()) stopWorker()
    }

    /** Call after the source or the adapter was changed in the meter page. */
    @Synchronized
    fun restart(context: Context) {
        stopWorker()
        if (users.isNotEmpty()) worker = Worker(context.applicationContext).also { it.start() }
    }

    private fun stopWorker() {
        worker?.close()
        worker = null
        latest = MeterData()
    }

    private class Worker(private val context: Context) : Thread("meter-feed") {
        private val log = DiagnosticLogger(context, "meter")
        @Volatile private var closed = false
        @Volatile private var socket: BluetoothSocket? = null

        fun close() {
            closed = true
            interrupt()
            runCatching { socket?.close() } // Also ends a connect() or read() that is still waiting.
        }

        /** An old worker that is still finishing must not overwrite the new one's numbers. */
        private fun publish(data: MeterData) = synchronized(MeterFeed) { if (!closed) latest = data }

        override fun run() {
            try {
                if (AppSettings.meterDemo(context)) runDemo() else runAdapter()
            } catch (_: InterruptedException) {
                // close() was called.
            }
        }

        private fun runDemo() {
            val startedAt = System.nanoTime()
            while (!closed) {
                publish(DemoDrive.at((System.nanoTime() - startedAt) / 1e9))
                sleep(100)
            }
        }

        private fun runAdapter() {
            val adapter = AppSettings.obdAdapter(context)
            if (adapter == null) {
                publish(MeterData(MeterStatus.NO_ADAPTER))
                return
            }
            while (!closed) {
                publish(MeterData(MeterStatus.CONNECTING))
                try {
                    connectAndRead(adapter.address)
                } catch (e: IOException) {
                    if (!closed) log.log("adapter: $e")
                    publish(MeterData(MeterStatus.ADAPTER_NOT_FOUND))
                } catch (e: SecurityException) {
                    log.log("adapter: no Bluetooth permission")
                    publish(MeterData(MeterStatus.ADAPTER_NOT_FOUND))
                } finally {
                    runCatching { socket?.close() }
                    socket = null
                }
                sleep(RETRY_MS)
            }
        }

        @SuppressLint("MissingPermission")
        private fun connectAndRead(address: String) {
            val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: throw IOException("this phone has no Bluetooth")
            if (!bluetooth.isEnabled) throw IOException("Bluetooth is off")
            val link = bluetooth.getRemoteDevice(address).createRfcommSocketToServiceRecord(SERIAL_PORT)
            socket = link
            if (closed) return
            link.connect()

            val elm = Elm327(link.inputStream, link.outputStream)
            elm.setUp()
            val supported = elm.supportedPids()
            log.log("car supports: ${supported.sorted().joinToString { "%02X".format(it) }}")
            if (supported.isEmpty()) {
                publish(MeterData(MeterStatus.CAR_SILENT))
                return
            }
            readForever(elm, ObdPid.entries.filter { it.number in supported })
        }

        /** Speed and engine speed change fast, so ask for them every round. The others take turns. */
        private fun readForever(elm: Elm327, available: List<ObdPid>) {
            val fast = available.filter { it == ObdPid.SPEED || it == ObdPid.RPM }
            val slow = available - fast.toSet()
            val values = mutableMapOf<ObdPid, Double>()
            var round = 0
            var silentRounds = 0
            while (!closed) {
                var gotAnswer = false
                val turn = if (slow.isEmpty()) emptyList() else listOf(slow[round % slow.size])
                for (pid in fast + turn) {
                    val value = ObdParser.value(elm.ask(pid.command), pid)
                    if (value == null) values.remove(pid) else values[pid] = value
                    if (value != null) gotAnswer = true
                }
                // Many cars don't report voltage, but the adapter can measure it at the OBD port.
                if (ObdPid.VOLTAGE !in available && round % 20 == 0) {
                    ObdParser.adapterVoltage(elm.ask("ATRV"))?.let { values[ObdPid.VOLTAGE] = it }
                }
                silentRounds = if (gotAnswer) 0 else silentRounds + 1
                if (silentRounds >= MAX_SILENT_ROUNDS) {
                    log.log("car stopped answering")
                    publish(MeterData(MeterStatus.CAR_SILENT))
                    return
                }
                if (gotAnswer) publish(MeterData(MeterStatus.LIVE, values.toMap()))
                round++
            }
        }
    }

    private const val RETRY_MS = 5_000L
    private const val MAX_SILENT_ROUNDS = 3
    /** The standard Bluetooth "serial port" service, which ELM327 adapters use. */
    private val SERIAL_PORT = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
}
