package dev.caraalink.home

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.view.View
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.dp

/** Signal bars, the current of the battery, its percentage and the battery, in the corner like on a phone. */
@SuppressLint("ViewConstructor")
class PhoneStatus(context: Context) : View(context) {
    private var bars = 0
    private var battery: PhoneBattery? = null
    private var flow: Int? = null
    private val steady = SteadyFlow()
    private var seconds = 0

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = size(2)
        color = FAINT
    }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Colors.TEXT
        textSize = size(21)
        typeface = Fonts.title
    }

    private val flowPaint = Paint(words).apply { textSize = size(18) }

    /** Draws only when something changed. */
    fun refresh() {
        val newBars = signalBars()
        val newBattery = PhoneBattery.now(context)
        val average = steady.add(BatteryFlow.now(context))
        val newFlow = if (seconds++ % 3 == 0) average else flow // a calm number is easier to read
        if (newBars == bars && newBattery == battery && newFlow == flow) return
        bars = newBars
        battery = newBattery
        flow = newFlow
        contentDescription = "Signal $bars of $MOST_BARS, battery ${battery ?: "unknown"} $flowWords"
        requestLayout() // the percentage may have become wider
        invalidate()
    }

    /** Of the SIM that is used for internet. No SIM or no signal is 0. */
    private fun signalBars(): Int {
        val phone = context.getSystemService(TelephonyManager::class.java) ?: return 0
        val sim = SubscriptionManager.getDefaultDataSubscriptionId()
        val used = if (sim == SubscriptionManager.INVALID_SUBSCRIPTION_ID) phone else phone.createForSubscriptionId(sim)
        return runCatching { used.signalStrength?.level }.getOrNull()?.coerceIn(0, MOST_BARS) ?: 0
    }

    private val flowWords get() = flow?.let(BatteryFlow::words).orEmpty()
    private val flowWide get() = if (flow == null) 0f else flowPaint.measureText(flowWords) + size(GAP)
    private val percent get() = battery?.let { "${it.percent}%" }.orEmpty()

    private val fullWidth get() = size(BARS_WIDE + GAP + GAP + BATTERY_WIDE + 6) + words.measureText(percent) + flowWide

    /** Long numbers make everything a little smaller, so it never lies over the map. */
    private val fit get() = (size(MOST_WIDE) / fullWidth).coerceAtMost(1f)

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        setMeasuredDimension((fullWidth * fit).toInt() + 1, size(TALL).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        canvas.scale(fit, fit, 0f, size(TALL / 2))
        for (i in 0 until MOST_BARS) {
            fill.color = if (i < bars) Colors.TEXT else FAINT
            val left = size(i * 7)
            canvas.drawRoundRect(left, size(TALL - 3 - 7 - i * 4), left + size(5), size(TALL - 3), size(1), size(1), fill)
        }
        var x = size(BARS_WIDE + GAP)
        flow?.let {
            flowPaint.color = if (it < 0) ORANGE else GREEN_WORDS
            canvas.drawText(flowWords, x, size(TALL / 2) - (flowPaint.ascent() + flowPaint.descent()) / 2, flowPaint)
            x += flowWide
        }
        canvas.drawText(percent, x, size(TALL / 2) - (words.ascent() + words.descent()) / 2, words)
        x += words.measureText(percent) + size(GAP)
        drawBattery(canvas, x)
    }

    private fun drawBattery(canvas: Canvas, x: Float) {
        val now = battery ?: return
        val top = size(4)
        val bottom = size(TALL - 4)
        val right = x + size(BATTERY_WIDE)
        val line = outline.strokeWidth / 2
        canvas.drawRoundRect(x + line, top + line, right - line, bottom - line, size(6), size(6), outline)
        fill.color = FAINT
        canvas.drawRoundRect(right + size(2), size(TALL / 2 - 3), right + size(5), size(TALL / 2 + 3), size(2), size(2), fill)

        // The phone says "charging" for any cable. The current tells whether it is true.
        val gaining = flow?.let { it > 0 } ?: now.charging
        fill.color = when {
            gaining -> GREEN
            now.percent <= 20 -> RED
            now.charging -> ORANGE
            else -> Colors.TEXT
        }
        val room = right - x - size(8)
        canvas.drawRoundRect(x + size(4), top + size(4), x + size(4) + room * now.percent / 100f, bottom - size(4), size(3), size(3), fill)
        if (gaining) drawBolt(canvas, (x + right) / 2)
    }

    private fun drawBolt(canvas: Canvas, middle: Float) {
        val bolt = Path().apply {
            moveTo(middle + size(2), size(6))
            lineTo(middle - size(5), size(TALL / 2 + 1))
            lineTo(middle - size(1), size(TALL / 2 + 1))
            lineTo(middle - size(2), size(TALL - 6))
            lineTo(middle + size(5), size(TALL / 2 - 1))
            lineTo(middle + size(1), size(TALL / 2 - 1))
            close()
        }
        fill.color = Colors.TEXT
        canvas.drawPath(bolt, fill)
    }

    private fun size(value: Int) = context.dp(value).toFloat()

    private companion object {
        const val MOST_BARS = 4
        const val TALL = 26
        const val MOST_WIDE = 208 // the column beside the map
        const val BARS_WIDE = 26
        const val BATTERY_WIDE = 42
        const val GAP = 10
        val FAINT = Color.parseColor("#66FFFFFF")
        val GREEN = Color.parseColor("#34C759")
        val GREEN_WORDS = Color.parseColor("#6BE38A")
        val ORANGE = Color.parseColor("#FFB454")
        val RED = Color.parseColor("#FF453A")
    }
}
