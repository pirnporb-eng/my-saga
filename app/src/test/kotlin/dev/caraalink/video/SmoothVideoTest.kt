package dev.caraalink.video

import android.media.MediaCodecInfo.CodecProfileLevel
import dev.caraalink.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmoothVideoTest {
    private var busy = false
    private var now = 0L
    private val shown = mutableListOf<Int>()
    private val skipped = mutableListOf<Int>()
    private val gate = NewestFrameGate({ busy }, { shown += it }, { skipped += it }, { now })

    @Test fun `a ready car gets every frame at once`() {
        for (i in 1..3) assertFalse(gate.onFrame(i))
        assertEquals(listOf(1, 2, 3), shown)
        assertTrue(skipped.isEmpty())
    }

    @Test fun `a busy car gets only the newest frame, and the last one is never lost`() {
        busy = true
        for (i in 1..3) assertTrue(gate.onFrame(i))
        assertEquals(listOf(1, 2), skipped)
        busy = false
        assertFalse(gate.retry())
        assertEquals(listOf(3), shown)
        assertFalse(gate.retry())
        assertEquals(listOf(3), shown)
    }

    @Test fun `a car that stays busy still gets a frame every 100 ms`() {
        busy = true
        for (i in 1..30) { gate.onFrame(i); now += 16 }
        assertTrue("shown=$shown", shown.size in 3..5)
        assertEquals(30, shown.size + skipped.size + if (gate.retry()) 1 else 0)
    }

    @Test fun `below a video nothing is drawn, and the newest frame is there when it goes away`() {
        var covered = true
        val gate = NewestFrameGate({ false }, { shown += it }, { skipped += it }, { now }, { covered })
        for (i in 1..30) { gate.onFrame(i); now += 16 }
        assertTrue(shown.isEmpty())
        covered = false
        assertFalse(gate.retry())
        assertEquals(listOf(30), shown)
    }

    @Test fun `automatic smoothness follows what the car asks for`() {
        assertEquals(60, AppSettings.frameRateFor("auto", carWantFps = 0))
        assertEquals(60, AppSettings.frameRateFor("auto", carWantFps = 60))
        assertEquals(30, AppSettings.frameRateFor("auto", carWantFps = 30))
        assertEquals(30, AppSettings.frameRateFor("30", carWantFps = 60))
        assertEquals(60, AppSettings.frameRateFor("60", carWantFps = 30))
    }

    @Test fun `the video level is high enough for the size and speed`() {
        assertEquals(CodecProfileLevel.AVCLevel31, CarVideoEncoder.levelFor(1024, 592, 30))
        assertEquals(CodecProfileLevel.AVCLevel32, CarVideoEncoder.levelFor(1024, 592, 60))
        assertEquals(CodecProfileLevel.AVCLevel4, CarVideoEncoder.levelFor(1920, 720, 30))
        assertEquals(CodecProfileLevel.AVCLevel42, CarVideoEncoder.levelFor(1920, 1072, 60))
    }
}
