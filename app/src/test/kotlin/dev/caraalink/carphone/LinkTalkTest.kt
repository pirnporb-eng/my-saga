package dev.caraalink.carphone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LinkTalkTest {
    private val here = InetAddress.getByName("127.0.0.1")
    private val phone = LinkedPhone.create("")

    private fun pairingServer(code: String, linked: LinkedBlockingQueue<String>, tooMany: AtomicInteger = AtomicInteger()) =
        LinkServer(LinkServer.Pairing(code, phone, { linked += it }, { tooMany.incrementAndGet() }), null, "Galaxy S23", {}, {}).apply { open(0) }

    @Test
    fun theRightCodeLinksBothPhones() {
        val linked = LinkedBlockingQueue<String>()
        val server = pairingServer("4827", linked)
        var stored: LinkedPhone? = null
        LinkClient.pair(here, null, "4827", "vivo X200 FE", server.port) { stored = it }
        assertEquals(phone.copy(name = "Galaxy S23"), stored)
        assertEquals("vivo X200 FE", linked.poll(3, TimeUnit.SECONDS))
        server.close()
    }

    @Test
    fun aWrongCodeGetsNothingAndFiveEndIt() {
        val linked = LinkedBlockingQueue<String>()
        val tooMany = AtomicInteger()
        val server = pairingServer("4827", linked, tooMany)
        repeat(5) {
            try {
                LinkClient.pair(here, null, "000$it", "x", server.port) { fail("stored") }
                fail("got in")
            } catch (_: LinkClient.WrongCode) {}
        }
        Thread.sleep(100)
        assertEquals(1, tooMany.get())
        // Now even the right one is too late.
        try {
            LinkClient.pair(here, null, "4827", "x", server.port) { fail("stored") }
            fail("got in")
        } catch (_: IOException) {}
        assertTrue(linked.isEmpty())
        server.close()
    }

    @Test
    fun onlyTheLinkedPhoneGetsIn() {
        val sockets = LinkedBlockingQueue<Socket>()
        val server = LinkServer(null, phone.key, "S23", {}, { sockets += it }).apply { open(0) }
        try {
            LinkClient.drive(here, null, LinkedPhone.create("").key, server.port)
            fail("a stranger got in")
        } catch (_: IOException) {}
        assertNull(sockets.poll(200, TimeUnit.MILLISECONDS))
        LinkClient.drive(here, null, phone.key, server.port).close()
        assertTrue(sockets.poll(3, TimeUnit.SECONDS) != null)
        server.close()
    }

    @Test
    fun aCarPhoneWithoutTheKeyIsRefused() {
        val server = LinkServer(null, LinkedPhone.create("").key, "fake", {}, {}).apply { open(0) }
        try {
            LinkClient.drive(here, null, phone.key, server.port)
            fail("trusted a fake car phone")
        } catch (_: IOException) {}
        server.close()
    }

    @Test
    fun linesArriveAndTheEndIsHeardOnce() {
        val sockets = LinkedBlockingQueue<Socket>()
        val server = LinkServer(null, phone.key, "S23", {}, { sockets += it }).apply { open(0) }
        val mine = LinkClient.drive(here, null, phone.key, server.port)
        val theirs = sockets.poll(3, TimeUnit.SECONDS)!!
        val lines = LinkedBlockingQueue<List<String>>()
        val ends = AtomicInteger()
        val done = CountDownLatch(2)
        val listener = object : LinkTalk.Listener {
            override fun onLine(talk: LinkTalk, words: List<String>) { lines += words }
            override fun onClosed(talk: LinkTalk, reason: String) { ends.incrementAndGet(); done.countDown() }
        }
        val a = LinkTalk(mine, listener).apply { start() }
        LinkTalk(theirs, listener).start()
        a.say("INFO 78 1 36")
        a.say("BYE")
        a.closeAfterSending("done")
        assertEquals(CarPhoneHealth(78, true, 36), CarPhoneHealth.read(lines.poll(3, TimeUnit.SECONDS)!!))
        assertEquals(listOf("BYE"), lines.poll(3, TimeUnit.SECONDS))
        assertTrue(done.await(3, TimeUnit.SECONDS))
        a.close("again")
        assertEquals(2, ends.get())
        server.close()
    }

    @Test
    fun aSilentPhoneIsNoticed() {
        val sockets = LinkedBlockingQueue<Socket>()
        val server = LinkServer(null, phone.key, "S23", {}, { sockets += it }).apply { open(0) }
        LinkClient.drive(here, null, phone.key, server.port) // never says anything again
        val closed = CountDownLatch(1)
        LinkTalk(sockets.poll(3, TimeUnit.SECONDS)!!, object : LinkTalk.Listener {
            override fun onLine(talk: LinkTalk, words: List<String>) {}
            override fun onClosed(talk: LinkTalk, reason: String) = closed.countDown()
        }).start()
        assertTrue(closed.await(7, TimeUnit.SECONDS))
        server.close()
    }

    @Test
    fun secretsStayOutOfTexts() {
        assertFalse(phone.toString().contains(phone.key) || phone.toString().contains(phone.password))
        assertEquals(phone, LinkedPhone.fromJson(phone.toJson()))
        assertNull(LinkedPhone.fromJson(null))
        assertNull(LinkedPhone.fromJson("{}"))
        // What Wi-Fi Direct allows for a name and a password.
        assertTrue(Regex("^DIRECT-[a-zA-Z0-9]{2}.*").matches(phone.network) && phone.network.length <= 32)
        assertTrue(phone.password.length in 8..63)
    }

    @Test
    fun heatIsReadFromTheLine() {
        assertTrue(CarPhoneHealth.read("INFO 50 1 45".split(' '))!!.isHot)
        assertFalse(CarPhoneHealth.read("INFO 50 1 44".split(' '))!!.isHot)
        assertNull(CarPhoneHealth.read("INFO x 1 44".split(' ')))
        assertNull(CarPhoneHealth.read("INFO 50".split(' ')))
    }
}
