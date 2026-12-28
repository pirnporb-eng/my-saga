package app.mysaga.player

import android.content.Context
import android.hardware.usb.UsbManager
import android.text.format.DateFormat
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The first page: the time on the left, and three large cards on the right. */
class HomePage(context: Context, openPage: (Int) -> Unit) : LinearLayout(context) {
    private val clock = ClockView(context)
    private val date = context.label("", 24f, Colors.MUTED, "sans-serif-light")
    private val usb = cardLine("")
    private val cards = listOf(
        card("Android Auto", cardLine("Not in this version yet")) { openPage(PAGE_CHECK) },
        card("Apps", cardLine("Everything on this player")) { openPage(PAGE_APPS) },
        card("USB", usb) { openPage(PAGE_CHECK) },
    )
    private val left = context.column().apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(clock)
        addView(date)
    }

    init {
        setPadding(context.dp(52), context.dp(28), context.dp(36), context.dp(12))
        addView(left, LayoutParams(0, MATCH_PARENT, 1.15f))
        val right = context.column()
        for (card in cards) {
            right.addView(card, LayoutParams(MATCH_PARENT, 0, 1f).apply { setMargins(0, context.dp(7), 0, context.dp(7)) })
        }
        addView(right, LayoutParams(0, MATCH_PARENT, 1f))
        refresh()
    }

    fun arrive() {
        left.arrive(0)
        cards.forEachIndexed { i, card -> card.arrive(i + 1) }
    }

    fun refresh() {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        clock.show(SimpleDateFormat(pattern, Locale.ENGLISH).format(now))
        date.text = SimpleDateFormat("EEEE, d MMMM", Locale.ENGLISH).format(now)
        val devices = (context.getSystemService(Context.USB_SERVICE) as? UsbManager)?.deviceList?.size ?: 0
        usb.text = if (devices == 0) "Nothing connected" else "Connected"
    }

    private fun cardLine(value: String) = context.label(value, 18f, Colors.MUTED)

    private fun card(title: String, line: TextView, open: () -> Unit) = context.column().apply {
        background = context.rounded(Colors.CARD, 22)
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(28), 0, context.dp(28), 0)
        addView(context.label(title, 27f, Colors.TEXT, "sans-serif-light"))
        addView(line, LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
        onPress(open)
    }
}
