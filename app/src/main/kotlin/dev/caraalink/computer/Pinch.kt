package dev.caraalink.computer

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import kotlin.math.abs

/**
 * Turns the wheel of the computer's mouse into two fingers that spread or pinch, because that is how Android Auto zooms.
 * The fingers stay down while the wheel turns. When they are as far apart or as close as they can be, they start again.
 */
class Pinch(private val width: () -> Int, private val height: () -> Int, private val touch: (MotionEvent) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var isDown = false
    private var downAt = 0L
    private var lastWheel = 0L
    private var x = 0f
    private var y = 0f
    private var spread = 0f // from the middle to each finger
    private var left = 1f // how much bigger the picture still has to get

    /** Must be called on the main thread. [bigger] is 1.2 for a fifth bigger. */
    fun zoom(atX: Float, atY: Float, bigger: Float) {
        lastWheel = SystemClock.uptimeMillis()
        left = (left * bigger).coerceIn(0.1f, 10f)
        if (isDown) return
        x = atX
        y = atY
        main.removeCallbacks(step)
        step.run()
    }

    private val step = object : Runnable {
        override fun run() {
            val now = SystemClock.uptimeMillis()
            if (abs(left - 1f) < 0.004f) {
                if (isDown && now - lastWheel > REST_MS) return up()
            } else {
                move()
            }
            main.postDelayed(this, STEP_MS)
        }
    }

    private fun move() {
        val part = left.coerceIn(0.94f, 1.06f) // a little at a time looks smooth
        val room = height() / 2f
        if (!isDown) {
            spread = room * if (left > 1f) 0.25f else 0.8f
            val far = room * MOST
            x = x.coerceIn(far, maxOf(far, width() - far))
            y = height() / 2f + (y - height() / 2f) * 0.4f
            down()
        }
        val next = spread * part
        if (next !in room * LEAST..room * MOST) return up()
        spread = next
        left /= part
        send(MotionEvent.ACTION_MOVE, 2)
    }

    private fun down() {
        isDown = true
        downAt = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 1)
        send(SECOND or MotionEvent.ACTION_POINTER_DOWN, 2)
    }

    private fun up() {
        send(SECOND or MotionEvent.ACTION_POINTER_UP, 2)
        send(MotionEvent.ACTION_UP, 1)
        isDown = false
    }

    fun stop() = main.removeCallbacks(step)

    private fun send(action: Int, fingers: Int) {
        val who = Array(2) { PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val where = Array(2) { PointerCoords().apply { x = this@Pinch.x + if (it == 0) -spread else spread; y = this@Pinch.y; pressure = 1f; size = 1f } }
        val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, fingers, who, where, 0, 0, 1f, 1f, 0, 0, 0, 0)
        touch(event)
        event.recycle()
    }

    private companion object {
        const val SECOND = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        const val STEP_MS = 16L
        const val REST_MS = 160L
        const val LEAST = 0.12f
        const val MOST = 0.86f
    }
}
