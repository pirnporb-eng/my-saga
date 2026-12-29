package dev.caraalink.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import app.mysaga.looks.arrive
import app.mysaga.looks.dp
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The widgets on their 4 by 4 cells. Holding one starts editing: then a finger moves widgets, the minus removes one
 * and the blue corner changes its size. The others make room while the finger is still down.
 */
@SuppressLint("ViewConstructor")
class HomeBoard(context: Context, start: List<Spot>, private val make: (Spot) -> HomeWidget) : ViewGroup(context) {
    /** May the page be changed now? Answers no, and says why, while the car moves. */
    var mayEdit: () -> Boolean = { true }
    var onEditing: (Boolean) -> Unit = {}
    var onChanged: (List<Spot>) -> Unit = {}

    var page = start
        private set
    var editing = false
        private set
    private val widgets = LinkedHashMap<Widget, HomeWidget>()

    private val gap = context.dp(15)
    private val badge = context.dp(16).toFloat()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private enum class Grip { MOVE, SIZE }

    private var held: Widget? = null
    private var grip = Grip.MOVE
    private var moves: Map<Pair<Int, Int>, List<Spot>> = emptyMap()
    private var resizes: Map<Size, List<Spot>> = emptyMap()
    private var downX = 0f
    private var downY = 0f
    private var fingerX = 0f
    private var fingerY = 0f
    private var gripX = 0f // from the widget's corner to the finger
    private var gripY = 0f

    init {
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(false)
        fill()
    }

    fun widget(of: Widget): HomeWidget? = widgets[of]

    fun refresh() = widgets.values.forEach(HomeWidget::refresh)

    fun arrive() = page.sortedBy { it.row * HomeGrid.SIDE + it.col }.forEachIndexed { i, spot -> widgets[spot.widget]?.view?.arrive(i) }

    // --- the page ---

    private fun fill() {
        val before = widgets.toMap()
        val sizes = page.associate { it.widget to it }
        for ((widget, old) in before) if (widget !in sizes) {
            removeView(old.view)
            widgets.remove(widget)
        }
        for (spot in page) if (spot.widget !in widgets) put(spot)
    }

    private fun put(spot: Spot) {
        widgets[spot.widget]?.let { removeView(it.view) }
        val made = make(spot)
        made.refresh()
        widgets[spot.widget] = made
        addView(made.view)
    }

    /** Shows another arrangement. Widgets glide from where they are to where they go. */
    fun show(next: List<Spot>) {
        if (next == page) return
        val old = page.associateBy { it.widget }
        page = next
        for (spot in next) {
            val before = old[spot.widget] ?: continue
            if (before.size != spot.size) put(spot)
            val view = widgets.getValue(spot.widget).view
            if (before == spot || spot.widget == held && grip == Grip.MOVE) continue
            val from = place(before)
            val to = place(spot)
            view.animate().cancel()
            view.translationX += from.left - to.left
            view.translationY += from.top - to.top
            view.animate().translationX(0f).translationY(0f).setStartDelay(0).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start()
        }
        fill()
        requestLayout()
        invalidate()
    }

    private fun change(next: List<Spot>) {
        show(next)
        onChanged(page)
    }

    fun reset(start: List<Spot>) = change(start)

    /** False when there is no room for it. */
    fun add(widget: Widget): Boolean {
        val next = HomeGrid.add(page, widget) ?: return false
        change(next)
        widgets[widget]?.view?.arrive(0)
        return true
    }

    // --- editing ---

    private fun edit() {
        if (editing) return
        editing = true
        for (widget in widgets.values) widget.view.apply {
            animate().cancel()
            alpha = 1f
            translationX = 0f
            translationY = 0f
            scaleX = 1f
            scaleY = 1f
        }
        onEditing(true)
        post(shake)
    }

    fun stopEditing() {
        if (!editing) return
        letGo()
        editing = false
        removeCallbacks(shake)
        for (widget in widgets.values) widget.view.rotation = 0f
        onEditing(false)
        invalidate()
    }

    /** The small shaking that says: you can move me now. */
    private val shake = object : Runnable {
        override fun run() {
            if (!editing) return
            val time = SystemClock.uptimeMillis() / 60.0
            page.forEachIndexed { i, spot -> widgets[spot.widget]?.view?.rotation = if (spot.widget == held) 0f else (0.55 / spot.size.wide * sin(time + i * 2)).toFloat() }
            invalidate() // the buttons on the corners move along
            postDelayed(this, 33)
        }
    }

    private val hold = Runnable {
        val cancel = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, downX, downY, 0)
        super.dispatchTouchEvent(cancel) // the widget must not also be pressed
        cancel.recycle()
        if (!mayEdit()) return@Runnable
        parent?.requestDisallowInterceptTouchEvent(true) // nor may the pages slide
        edit()
        widgetAt(downX, downY)?.let { grab(it, Grip.MOVE) }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        fingerX = event.x
        fingerY = event.y
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
        }
        if (editing) {
            editWith(event)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                removeCallbacks(hold)
                if (widgetAt(downX, downY) != null) postDelayed(hold, HOLD_MS)
            }
            MotionEvent.ACTION_MOVE -> if (hypot(event.x - downX, event.y - downY) > slop) removeCallbacks(hold)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(hold)
        }
        return super.dispatchTouchEvent(event) || event.actionMasked == MotionEvent.ACTION_DOWN && widgetAt(downX, downY) != null
    }

    private fun editWith(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val minus = page.find { near(place(it).left, place(it).top) }
                val corner = page.find { it.widget.sizes.size > 1 && near(place(it).right, place(it).bottom) }
                when {
                    minus != null -> change(page - minus)
                    corner != null -> grab(corner.widget, Grip.SIZE)
                    else -> widgetAt(downX, downY)?.let { grab(it, Grip.MOVE) }
                }
            }
            MotionEvent.ACTION_MOVE -> followFinger()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> letGo()
        }
    }

    private fun near(x: Int, y: Int) = hypot(downX - x, downY - y) < context.dp(32)

    private fun widgetAt(x: Float, y: Float) = page.find { place(it).contains(x.toInt(), y.toInt()) }?.widget

    private fun grab(widget: Widget, how: Grip) {
        val spot = page.first { it.widget == widget }
        val now = place(spot)
        held = widget
        grip = how
        gripX = fingerX - if (how == Grip.MOVE) now.left else now.right
        gripY = fingerY - if (how == Grip.MOVE) now.top else now.bottom
        if (how == Grip.SIZE) {
            resizes = HomeGrid.resizes(page, widget)
            return
        }
        moves = HomeGrid.moves(page, widget)
        widgets.getValue(widget).view.apply {
            bringToFront()
            animate().cancel()
            animate().scaleX(1.04f).scaleY(1.04f).setStartDelay(0).setDuration(140).start()
        }
    }

    private fun followFinger() {
        val widget = held ?: return
        val spot = page.first { it.widget == widget }
        if (grip == Grip.SIZE) {
            val now = place(spot)
            val wide = (fingerX - gripX - now.left + gap) / (cellWidth + gap)
            val high = (fingerY - gripY - now.top + gap) / (cellHeight + gap)
            resizes.minByOrNull { (size, _) -> abs(size.wide - wide) + abs(size.high - high) }?.let { show(it.value) }
            return
        }
        val col = (fingerX - gripX) / (cellWidth + gap)
        val row = (fingerY - gripY) / (cellHeight + gap)
        moves.minByOrNull { (cell, _) -> hypot(cell.first - col, cell.second - row) }?.let { show(it.value) }
        putUnderFinger()
    }

    private fun putUnderFinger() {
        val widget = held?.takeIf { grip == Grip.MOVE } ?: return
        val view = widgets.getValue(widget).view
        view.translationX = fingerX - gripX - view.left
        view.translationY = fingerY - gripY - view.top
    }

    private fun letGo() {
        val widget = held ?: return
        held = null
        widgets[widget]?.view?.animate()?.scaleX(1f)?.scaleY(1f)?.translationX(0f)?.translationY(0f)?.setStartDelay(0)?.setDuration(220)?.start()
        onChanged(page)
        invalidate()
    }

    // --- layout and drawing ---

    private val cellWidth get() = (width - 3 * gap) / 4f
    private val cellHeight get() = (height - 3 * gap) / 4f

    private fun place(spot: Spot, wide: Int = width, high: Int = height): Rect {
        val cellW = (wide - 3 * gap) / 4f
        val cellH = (high - 3 * gap) / 4f
        val left = spot.col * (cellW + gap)
        val top = spot.row * (cellH + gap)
        return Rect(left.toInt(), top.toInt(), (left + spot.size.wide * (cellW + gap) - gap).toInt(), (top + spot.size.high * (cellH + gap) - gap).toInt())
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val wide = MeasureSpec.getSize(widthSpec)
        val high = MeasureSpec.getSize(heightSpec)
        setMeasuredDimension(wide, high)
        for (spot in page) {
            val place = place(spot, wide, high)
            widgets[spot.widget]?.view?.measure(exactly(place.width()), exactly(place.height()))
        }
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (spot in page) place(spot, r - l, b - t).let { widgets[spot.widget]?.view?.layout(it.left, it.top, it.right, it.bottom) }
        putUnderFinger()
    }

    private val dashes = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#CCFFFFFF")
        strokeWidth = context.dp(3).toFloat()
        pathEffect = DashPathEffect(floatArrayOf(context.dp(9).toFloat(), context.dp(7).toFloat()), 0f)
    }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F2F2F7") }
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0A62F0") }
    private val dark = stroke("#1C1C1E")
    private val light = stroke("#FFFFFF")

    private fun stroke(color: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = context.dp(3).toFloat()
        this.color = Color.parseColor(color)
    }

    /** Where the held widget will land. */
    override fun onDraw(canvas: Canvas) {
        val widget = held?.takeIf { grip == Grip.MOVE } ?: return
        val place = place(page.first { it.widget == widget })
        val round = context.dp(30).toFloat()
        canvas.drawRoundRect(place.left.toFloat(), place.top.toFloat(), place.right.toFloat(), place.bottom.toFloat(), round, round, dashes)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!editing) return
        for (spot in page) {
            if (spot.widget == held && grip == Grip.MOVE) continue
            val view: View = widgets[spot.widget]?.view ?: continue
            val left = view.left + view.translationX
            val top = view.top + view.translationY
            val part = badge * 0.42f
            canvas.drawCircle(left + part, top + part, badge, white)
            canvas.drawLine(left, top + part, left + 2 * part, top + part, dark)
            if (spot.widget.sizes.size < 2) continue
            val x = left + view.width - part
            val y = top + view.height - part
            canvas.drawCircle(x, y, badge, blue)
            canvas.drawLine(x - part, y - part, x + part, y + part, light)
            canvas.drawLine(x + part, y + part, x + part, y, light)
            canvas.drawLine(x + part, y + part, x, y + part, light)
            canvas.drawLine(x - part, y - part, x - part, y, light)
            canvas.drawLine(x - part, y - part, x, y - part, light)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(hold)
        removeCallbacks(shake)
    }

    private companion object {
        const val HOLD_MS = 500L
    }
}
