package dev.caraalink.carphone

import dev.caraalink.link.MirrorDataChannel
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The car asks for one picture, waits for it, and only then asks for the next. Over Wi-Fi every question would cost
 * a whole trip to the driver's phone and back: a real log of 2026-12-30 had 90 ms and 7 pictures a second.
 * So the car phone asks ahead, keeps the next few pictures here, and answers the car itself.
 *
 * How far ahead follows the car: more when it often had to wait, less when pictures only lie here getting old. A car
 * that waits now and then is better than one that shows everything late: the driver feels the delay in every touch.
 * No picture is ever left out, because each one builds on the one before.
 *
 * A car that doesn't ask but takes what comes gets every byte untouched.
 */
class PictureQueue(
    private val toPhone: (ByteArray) -> Unit,
    private val toCar: (ByteArray) -> Unit,
    /** Milliseconds to the driver's phone and back, or null while it isn't known. */
    private val delayMs: () -> Int?,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private enum class Mode { UNKNOWN, ASKING, UNTOUCHED }

    private var mode = Mode.UNKNOWN
    val isAsking @Synchronized get() = mode == Mode.ASKING

    private var fromCar = ByteArray(0)
    private val fromPhone = Pieces()
    /** The decoder's settings travel together with the picture behind them, as one answer. */
    private var settings: ByteArray? = null

    private val ready = ArrayDeque<ByteArray>()
    /** Asked of the phone and not answered yet. */
    private var asked = 0
    /** Since when the car waits for each of its questions. */
    private val waiting = ArrayDeque<Long>()

    /** Pictures that may be on the way or lie here. */
    var ahead = START
        private set
    private var questions = 0
    private var hadToWait = 0
    private var left = 0

    @Synchronized
    fun onCar(data: ByteArray) {
        if (mode == Mode.UNTOUCHED) return toPhone(data)
        fromCar += data
        while (fromCar.size >= HEAD) {
            val head = ByteBuffer.wrap(fromCar).order(ByteOrder.LITTLE_ENDIAN)
            val type = head.getShort(0).toInt() and 0xFFFF
            val size = HEAD + (head.getShort(2).toInt() and 0xFFFF)
            if (mode == Mode.UNKNOWN) {
                if (type != MirrorDataChannel.REQ_DATA_NEXT) return leaveUntouched()
                mode = Mode.ASKING
            }
            if (fromCar.size < size) return
            fromCar = fromCar.copyOfRange(size, fromCar.size)
            if (type == MirrorDataChannel.REQ_DATA_NEXT) onQuestion() else toCar(NOT_SUPPORTED) // what the phone would say
        }
    }

    @Synchronized
    fun onPhone(data: ByteArray, count: Int = data.size) {
        if (mode == Mode.UNKNOWN) leaveUntouched() // it came without a question
        if (mode == Mode.UNTOUCHED) return toCar(data.copyOf(count))
        fromPhone.add(data, count, ::onPiece)
    }

    /** Call it a few times a second. The car mustn't wait forever while nothing on the screen changes. */
    @Synchronized
    fun tick() {
        while (waiting.isNotEmpty() && nowMs() - waiting.first() >= STILL_MS) {
            waiting.removeFirst()
            toCar(MirrorDataChannel.NO_FRAME)
        }
    }

    private fun leaveUntouched() {
        mode = Mode.UNTOUCHED
        if (fromCar.isNotEmpty()) toPhone(fromCar)
        fromCar = ByteArray(0)
    }

    private fun onQuestion() {
        val next = ready.removeFirstOrNull()
        if (next == null) {
            waiting.addLast(nowMs())
            hadToWait++
        } else {
            toCar(next)
            left += ready.size
        }
        if (++questions >= LOOK_AFTER) {
            val tooMany = left / questions
            if (tooMany > 0) ahead = maxOf(LEAST, ahead - tooMany) else if (hadToWait > questions / 4) ahead++
            questions = 0
            hadToWait = 0
            left = 0
        }
        askAhead()
    }

    private fun onPiece(piece: ByteArray) {
        if (piece.size == MirrorDataChannel.NO_FRAME.size) { // "nothing new": the car needn't know
            asked = maxOf(0, asked - 1)
            return askAhead()
        }
        val held = settings
        if (held == null && isSettings(piece)) {
            settings = piece
            return
        }
        settings = null
        asked = maxOf(0, asked - 1)
        val picture = if (held == null) piece else held + piece
        if (waiting.isEmpty()) {
            ready.addLast(picture)
        } else {
            waiting.removeFirst()
            toCar(picture)
        }
        askAhead()
    }

    /** Enough to fill the way there and back at 60 pictures a second. More would only add delay. */
    private fun most(): Int = delayMs()?.let { (it * 3 / 2 / PICTURE_MS + 2).coerceIn(LEAST, MOST) } ?: START

    private fun askAhead() {
        ahead = minOf(ahead, most())
        // Every question of the car needs one on its way, however many it sends.
        val wanted = maxOf(ahead, waiting.size)
        while (asked + ready.size < wanted) {
            asked++
            toPhone(QUESTION)
        }
    }

    /** Cuts what comes from the phone into whole pictures, each with its size in front. */
    private class Pieces {
        private val head = ByteArray(4)
        private var headCount = 0
        private var piece: ByteArray? = null
        private var pieceCount = 0

        fun add(data: ByteArray, count: Int, onPiece: (ByteArray) -> Unit) {
            var at = 0
            while (at < count) {
                var now = piece
                if (now == null) {
                    head[headCount++] = data[at++]
                    if (headCount < head.size) continue
                    headCount = 0
                    val size = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN).int
                    if (size !in 0..BIGGEST) throw java.io.IOException("a picture of $size bytes can't be right")
                    now = ByteArray(head.size + size)
                    head.copyInto(now)
                    piece = now
                    pieceCount = head.size
                }
                val part = minOf(count - at, now.size - pieceCount)
                data.copyInto(now, pieceCount, at, at + part)
                at += part
                pieceCount += part
                if (pieceCount == now.size) {
                    piece = null
                    onPiece(now)
                }
            }
        }
    }

    companion object {
        private const val HEAD = 8
        private const val START = 6
        private const val LEAST = 2
        private const val MOST = 16
        private const val PICTURE_MS = 16
        private const val LOOK_AFTER = 12
        /** As long as the driver's phone waits before it says "nothing new". */
        private const val STILL_MS = 200L
        private const val BIGGEST = 8 * 1024 * 1024
        private val QUESTION = ByteArray(HEAD).also { it[0] = MirrorDataChannel.REQ_DATA_NEXT.toByte() }
        private val NOT_SUPPORTED = ByteArray(HEAD).also { it[0] = 0x02; it[1] = 0x7F }

        /** Only the H.264 settings (SPS, PPS) and no picture. [piece] still has its size in front. */
        internal fun isSettings(piece: ByteArray): Boolean {
            var found = false
            var i = 4
            while (i + 3 < piece.size) {
                if (piece[i].toInt() == 0 && piece[i + 1].toInt() == 0 && piece[i + 2].toInt() == 1) {
                    when (piece[i + 3].toInt() and 31) {
                        7, 8 -> found = true
                        1, 5 -> return false
                    }
                    i += 3
                }
                // Settings are a few dozen bytes. No need to search a whole picture.
                if (++i > 1_000) return false
            }
            return found
        }
    }
}
