package dev.caraalink.meter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import dev.caraalink.R
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws the meter: a big speed number inside an engine speed ring, and four small readings beside it.
 * The same view is used on the car screen and in the phone's preview.
 */
class MeterView(context: Context) : View(context) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = RectF()

    /** The ring glides to the newest value instead of jumping. */
    private var shownRpm = 0f

    private val redrawSoon = Runnable { invalidate() }

    override fun onDetachedFromWindow() {
        removeCallbacks(redrawSoon)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(BACKGROUND)
        val data = MeterFeed.latest
        val targetRpm = (data[ObdPid.RPM] ?: 0.0).toFloat()
        shownRpm += (targetRpm - shownRpm) * 0.35f

        val wide = width >= height
        val dialArea = if (wide) RectF(0f, 0f, width * 0.55f, height.toFloat()) else RectF(0f, 0f, width.toFloat(), height * 0.55f)
        val tileArea = if (wide) RectF(dialArea.right, 0f, width.toFloat(), height.toFloat()) else RectF(0f, dialArea.bottom, width.toFloat(), height.toFloat())
        drawDial(canvas, dialArea, data)
        drawTiles(canvas, tileArea, data)
        drawStatus(canvas, dialArea, data.status)

        removeCallbacks(redrawSoon)
        postDelayed(redrawSoon, FRAME_MS)
    }

    private fun drawDial(canvas: Canvas, area: RectF, data: MeterData) {
        val radius = min(area.width(), area.height()) * 0.40f
        val cx = area.centerX()
        val cy = area.centerY() + radius * 0.06f
        ring.set(cx - radius, cy - radius, cx + radius, cy + radius)

        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeWidth = radius * 0.13f
        paint.color = TRACK
        canvas.drawArc(ring, START_ANGLE, SWEEP, false, paint)
        // The red zone is always visible, so its start is easy to see.
        val redFrom = RED_RPM / MAX_RPM * SWEEP
        paint.color = RED_ZONE
        canvas.drawArc(ring, START_ANGLE + redFrom, SWEEP - redFrom, false, paint)
        paint.color = if (shownRpm >= RED_RPM) RED else ACCENT
        canvas.drawArc(ring, START_ANGLE, (shownRpm / MAX_RPM).coerceIn(0f, 1f) * SWEEP, false, paint)

        val speed = data[ObdPid.SPEED]?.roundToInt()?.toString() ?: NOTHING
        text(canvas, speed, cx, cy + radius * 0.22f, radius * 0.78f, TEXT, bold = true)
        text(canvas, "km/h", cx, cy + radius * 0.45f, radius * 0.17f, MUTED)
        val rpm = data[ObdPid.RPM]?.let { "${(it / 10).roundToInt() * 10} rpm" } ?: "$NOTHING rpm"
        text(canvas, rpm, cx, cy + radius * 0.88f, radius * 0.20f, TEXT, bold = true)
    }

    private fun drawTiles(canvas: Canvas, area: RectF, data: MeterData) {
        val coolant = data[ObdPid.COOLANT_TEMP]
        val volts = data[ObdPid.VOLTAGE]
        val fuel = data[ObdPid.FUEL_LEVEL]
        val load = data[ObdPid.ENGINE_LOAD]
        val tiles = listOf(
            Tile(R.string.meter_coolant, coolant?.let { "${it.roundToInt()}°C" }, coolantColor(coolant)),
            Tile(R.string.meter_battery, volts?.let { "%.1f V".format(it) }, if (volts != null && volts < LOW_VOLTS) AMBER else TEXT),
            Tile(R.string.meter_fuel, fuel?.let { "${it.roundToInt()}%" }, if (fuel != null && fuel < LOW_FUEL) AMBER else TEXT),
            Tile(R.string.meter_load, load?.let { "${it.roundToInt()}%" }, TEXT),
        )
        val gap = min(width, height) * 0.03f
        val tileWidth = (area.width() - gap * 3) / 2
        val tileHeight = (area.height() - gap * 3) / 2
        tiles.forEachIndexed { i, tile ->
            val left = area.left + gap + (i % 2) * (tileWidth + gap)
            val top = area.top + gap + (i / 2) * (tileHeight + gap)
            paint.style = Paint.Style.FILL
            paint.color = SURFACE
            canvas.drawRoundRect(left, top, left + tileWidth, top + tileHeight, gap, gap, paint)
            val cx = left + tileWidth / 2
            val size = min(tileWidth * 0.24f, tileHeight * 0.34f)
            text(canvas, context.getString(tile.label), cx, top + tileHeight * 0.32f, size * 0.5f, MUTED)
            text(canvas, tile.value ?: NOTHING, cx, top + tileHeight * 0.70f, size, tile.color, bold = true)
        }
    }

    /** Says plainly when the numbers are made up, or why there are none. */
    private fun drawStatus(canvas: Canvas, area: RectF, status: MeterStatus) {
        val label = when (status) {
            MeterStatus.LIVE -> return
            MeterStatus.DEMO -> R.string.meter_status_demo
            MeterStatus.OFF, MeterStatus.CONNECTING -> R.string.meter_status_connecting
            MeterStatus.NO_ADAPTER -> R.string.meter_status_no_adapter
            MeterStatus.ADAPTER_NOT_FOUND -> R.string.meter_status_adapter_not_found
            MeterStatus.CAR_SILENT -> R.string.meter_status_car_silent
        }
        val size = min(area.width(), area.height()) * 0.05f
        text(canvas, context.getString(label), area.centerX(), area.top + size * 1.5f, size, AMBER, bold = true)
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, bold: Boolean = false) {
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize = size
        paint.color = color
        canvas.drawText(value, x, y, paint)
    }

    private fun coolantColor(celsius: Double?): Int = when {
        celsius == null -> TEXT
        celsius >= HOT_COOLANT -> RED
        celsius >= WARM_COOLANT -> AMBER
        else -> TEXT
    }

    private class Tile(val label: Int, val value: String?, val color: Int)

    private companion object {
        const val FRAME_MS = 100L
        const val START_ANGLE = 135f
        const val SWEEP = 270f
        const val NOTHING = "--"

        // General limits for a small petrol engine, NOT Proton's official numbers. Change them here.
        const val MAX_RPM = 7000f
        const val RED_RPM = 6000f
        const val WARM_COOLANT = 105.0
        const val HOT_COOLANT = 112.0
        const val LOW_VOLTS = 11.8
        const val LOW_FUEL = 12.0

        val BACKGROUND = Color.parseColor("#0A0E12")
        val SURFACE = Color.parseColor("#121A20")
        val TRACK = Color.parseColor("#1E2A32")
        val RED_ZONE = Color.parseColor("#5A1F24")
        val ACCENT = Color.parseColor("#5EEAD4")
        val TEXT = Color.parseColor("#E8F1F2")
        val MUTED = Color.parseColor("#8AA3A8")
        val AMBER = Color.parseColor("#FBBF24")
        val RED = Color.parseColor("#F87171")
    }
}
