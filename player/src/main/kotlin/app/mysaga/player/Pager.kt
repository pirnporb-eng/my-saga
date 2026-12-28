package app.mysaga.player

import android.annotation.SuppressLint
import android.content.Context
import android.view.Choreographer
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.roundToInt

/** Pages side by side. They stay under the finger, and a spring takes over when it lets go. */
class Pager(context: Context) : ViewGroup(context), Choreographer.FrameCallback {

    /** Called for every step of a movement, with the page position: 0 is the first page, 0.5 is halfway. */
    var onMove: (Float) -> Unit = {}

    /** Called after a movement, with how smooth it was. */
    var onMeasured: (String) -> Unit = {}

    private val spring = Spring()
    private val meter = FrameMeter()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val topSpeed = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()

    private var position = 0f
    private var startPage = 0
    private var moving = false
    private var dragging = false
    private var settling = false
    private var lastFrame = 0L

    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var velocity: VelocityTracker? = null

    /** The page shown now, or the one it is moving to. */
    val page get() = (if (settling) spring.target else position).roundToInt()

    private val lastPage get() = maxOf(0, childCount - 1)

    fun setPages(pages: List<View>) {
        removeAllViews()
        for (page in pages) {
            if (moving) page.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            addView(page)
        }
        if (page > lastPage) goTo(lastPage)
    }

    fun goTo(page: Int) {
        if (dragging) return
        settle(page.coerceIn(0, lastPage), if (settling) spring.speed else 0f)
    }

    // --- touch ---

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        track(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.x
                // A finger on a page that is still flying catches it.
                if (settling && abs(position - spring.target) > 0.02f) beginDrag(event.x)
            }
            MotionEvent.ACTION_MOVE -> followFinger(event)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> forgetVelocity()
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility") // Taps belong to the pages; this view only slides them.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        track(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> followFinger(event)
            MotionEvent.ACTION_UP -> {
                followFinger(event)
                endDrag(flingSpeed())
            }
            MotionEvent.ACTION_CANCEL -> endDrag(0f)
        }
        return true
    }

    private fun followFinger(event: MotionEvent) {
        val dx = event.x - downX
        if (!dragging && abs(dx) > slop && abs(dx) > abs(event.y - downY)) {
            // Start from where the finger began, so a quick flick loses none of its way.
            beginDrag(downX + if (dx > 0) slop else -slop)
        }
        if (!dragging) return
        dragBy(lastX - event.x)
        lastX = event.x
    }

    private fun beginDrag(x: Float) {
        parent?.requestDisallowInterceptTouchEvent(true)
        startPage = page
        settling = false
        dragging = true
        lastX = x
        beginMoving()
    }

    private fun dragBy(pixels: Float) {
        val pastTheEnd = position < 0f || position > lastPage
        val grip = if (pastTheEnd) 0.35f else 1f // the ends pull back a little
        moveTo(position + grip * pixels / width)
    }

    private fun endDrag(speed: Float) {
        forgetVelocity()
        if (!dragging) return
        dragging = false
        // Where the page would end up with the push it was given, at most one page away.
        val next = (position + speed * 0.18f).roundToInt()
            .coerceIn(startPage - 1, startPage + 1)
            .coerceIn(0, lastPage)
        settle(next, speed)
    }

    private fun track(event: MotionEvent) {
        val tracker = velocity ?: VelocityTracker.obtain().also { velocity = it }
        tracker.addMovement(event)
    }

    /** In pages per second. A finger moving left goes to a later page. */
    private fun flingSpeed(): Float {
        val tracker = velocity ?: return 0f
        tracker.computeCurrentVelocity(1000, topSpeed)
        return -tracker.xVelocity / width
    }

    private fun forgetVelocity() {
        velocity?.recycle()
        velocity = null
    }

    // --- movement ---

    private fun settle(page: Int, speed: Float) {
        spring.start(position, page.toFloat(), speed)
        settling = true
        beginMoving()
    }

    private fun beginMoving() {
        if (moving) return
        moving = true
        lastFrame = 0L
        meter.start()
        // While they move, the pages are pictures held by the graphics chip, not redrawn every frame.
        for (i in 0 until childCount) getChildAt(i).setLayerType(View.LAYER_TYPE_HARDWARE, null)
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun doFrame(nanos: Long) {
        if (!moving) return
        if (settling) {
            meter.frame(nanos)
            val seconds = if (lastFrame == 0L) 1f / 60 else (nanos - lastFrame) / 1e9f
            val arrived = spring.step(seconds.coerceAtMost(0.1f))
            moveTo(spring.value)
            if (arrived) {
                stopMoving()
                return
            }
        } else {
            meter.start() // a finger may rest, so only the free movement is measured
        }
        lastFrame = nanos
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopMoving() {
        moving = false
        settling = false
        for (i in 0 until childCount) getChildAt(i).setLayerType(View.LAYER_TYPE_NONE, null)
        meter.result()?.let(onMeasured)
    }

    private fun moveTo(newPosition: Float) {
        position = newPosition
        placePages()
        onMove(newPosition)
    }

    private fun placePages() {
        for (i in 0 until childCount) {
            val page = getChildAt(i)
            val away = i - position
            // A page out of sight is not drawn at all.
            page.visibility = if (abs(away) < 1f) View.VISIBLE else View.INVISIBLE
            page.translationX = away * width
            page.alpha = 1f - 0.6f * abs(away).coerceAtMost(1f)
            val size = 1f - 0.06f * abs(away).coerceAtMost(1f)
            page.scaleX = size
            page.scaleY = size
        }
    }

    // --- layout ---

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec))
        val w = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
        val h = MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).layout(0, 0, r - l, b - t)
        placePages()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Choreographer.getInstance().removeFrameCallback(this)
        moving = false
        forgetVelocity()
    }
}
