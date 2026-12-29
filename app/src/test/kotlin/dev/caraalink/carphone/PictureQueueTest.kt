package dev.caraalink.carphone

import dev.caraalink.link.MirrorDataChannel
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.PriorityQueue

/** Runs on a pretend clock, so that Wi-Fi can be slow without the test being slow. */
class PictureQueueTest {
    private val question = ByteArray(8).also { it[0] = 0x72 }
    private fun picture(number: Int) = MirrorDataChannel.frame(ByteBuffer.allocate(9).put(byteArrayOf(0, 0, 0, 1, 0x41)).putInt(number).array())
    private fun numberOf(piece: ByteArray) = ByteBuffer.wrap(piece).getInt(piece.size - 4)

    /** The driver's phone makes [fps] pictures, the car takes [carMs] for each one, and Wi-Fi needs [wifiMs] there and back. */
    private inner class Drive(val wifiMs: Long, val fps: Int, val carMs: Long, val isAhead: Boolean = true) {
        private inner class Event(val at: Long, val order: Int, val run: () -> Unit)
        private val events = PriorityQueue<Event>(compareBy<Event> { it.at }.thenBy { it.order })
        private var count = 0
        var now = 0L
        private var pending = 0
        private var made = 0
        private val waitingInPhone = ArrayDeque<Int>()
        private val madeAt = HashMap<Int, Long>()
        val shown = ArrayList<Int>()
        val ages = ArrayList<Long>()
        val queue = PictureQueue({ data -> later(wifiMs / 2) { repeat(data.size / 8) { phoneAsked() } } }, ::carGets, { wifiMs.toInt() }, { now })

        fun later(ms: Long, run: () -> Unit) { events += Event(now + ms, count++, run) }

        private fun phoneSends(n: Int) = later(wifiMs / 2) { if (isAhead) queue.onPhone(picture(n)) else carGets(picture(n)) }
        private fun phoneAsked() { waitingInPhone.removeFirstOrNull()?.let(::phoneSends) ?: pending++ }
        private fun phoneMakes() {
            // The real one makes no new picture while an older one still waits.
            if (waitingInPhone.isEmpty()) {
                val n = made++
                madeAt[n] = now
                if (pending > 0) { pending--; phoneSends(n) } else waitingInPhone.addLast(n)
            }
            later(1_000L / fps, ::phoneMakes)
        }
        private fun carAsks() { if (isAhead) queue.onCar(question) else later(wifiMs / 2, ::phoneAsked) }
        private fun carGets(piece: ByteArray) {
            if (piece.size > 4) { val n = numberOf(piece); shown += n; ages += now - madeAt[n]!! }
            later(carMs, ::carAsks)
        }
        private fun tick() { queue.tick(); later(20, ::tick) }

        fun run(ms: Long): Drive {
            carAsks(); phoneMakes(); tick()
            while (events.first().at < ms) { val next = events.remove(); now = next.at; next.run() }
            return this
        }
        val perSecond get() = shown.size * 1_000 / now
        fun ageAtTheEnd() = ages.takeLast(100).average()
    }

    @Test
    fun askingAheadMakesSlowWifiSmooth() {
        val before = Drive(90, 60, 17, isAhead = false).run(20_000)
        val after = Drive(90, 60, 17).run(20_000)
        println("90 ms: before ${before.perSecond}/s, after ${after.perSecond}/s, age ${after.ageAtTheEnd()} ms")
        assertTrue("before ${before.perSecond}", before.perSecond < 12)
        assertTrue("after ${after.perSecond}", after.perSecond >= 50)
        assertEquals("none left out, none twice", after.shown.indices.toList(), after.shown)
    }

    @Test
    fun picturesDontGetOldWhileTheCarIsSlow() {
        for ((wifi, car) in listOf(90L to 33L, 20L to 33L, 90L to 60L, 200L to 25L)) {
            val drive = Drive(wifi, 60, car).run(30_000)
            println("wifi $wifi car $car: ${drive.perSecond}/s, age ${drive.ageAtTheEnd()} ms, ahead ${drive.queue.ahead}")
            assertTrue("$wifi/$car: ${drive.perSecond}", drive.perSecond >= 1_000 / car * 8 / 10)
            assertTrue("$wifi/$car: ${drive.ageAtTheEnd()}", drive.ageAtTheEnd() < wifi / 2 + 4 * car)
        }
    }

    @Test
    fun aStillScreenAnswersNothingNewInTime() {
        var now = 0L
        val car = ArrayList<ByteArray>()
        val queue = PictureQueue({}, { car += it }, { 90 }, { now })
        queue.onCar(question)
        now = 199; queue.tick()
        assertEquals(0, car.size)
        now = 200; queue.tick(); queue.tick()
        assertEquals(1, car.size)
        assertArrayEquals(MirrorDataChannel.NO_FRAME, car[0])
        // The phone's own "nothing new" isn't passed on, but it is asked again.
        queue.onPhone(MirrorDataChannel.NO_FRAME)
        assertEquals(1, car.size)
        queue.onPhone(picture(5)) // nobody waits now, so it is kept
        assertEquals(1, car.size)
        queue.onCar(question)
        assertEquals(5, numberOf(car[1]))
    }

    @Test
    fun settingsComeTogetherWithTheirPictureEvenInSmallParts() {
        val car = ArrayList<ByteArray>()
        val queue = PictureQueue({}, { car += it }, { 90 })
        val settings = MirrorDataChannel.frame(byteArrayOf(0, 0, 0, 1, 0x67, 1, 2, 0, 0, 0, 1, 0x68, 3))
        queue.onCar(question)
        for (byte in settings + picture(1) + picture(2)) queue.onPhone(byteArrayOf(byte))
        assertEquals(1, car.size)
        assertArrayEquals(settings + picture(1), car[0])
        queue.onCar(question)
        assertArrayEquals(picture(2), car[1])
    }

    @Test
    fun aCarThatDoesNotAskGetsEveryByteUntouched() {
        val car = ArrayList<ByteArray>()
        val phone = ArrayList<ByteArray>()
        val queue = PictureQueue({ phone += it }, { car += it }, { 90 })
        queue.onPhone(byteArrayOf(9, 9, 9))
        queue.onCar(question)
        assertArrayEquals(byteArrayOf(9, 9, 9), car.single())
        assertArrayEquals(question, phone.single())
    }
}
