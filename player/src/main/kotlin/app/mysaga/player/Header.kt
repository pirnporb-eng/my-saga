package app.mysaga.player

import android.content.Context
import android.hardware.usb.UsbManager
import android.text.format.DateFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The line at the top: where you are on the left, USB and the time on the right. */
class Header(context: Context, goBack: () -> Unit) : LinearLayout(context) {
    private val back = context.label("\u2039", 40f, Colors.TEXT, "sans-serif-light").apply {
        gravity = Gravity.CENTER
        contentDescription = "Back"
        visibility = View.GONE
        onPress(goBack)
    }
    private val title = context.label("", 23f, Colors.TEXT)
    private val usb = context.label("USB connected", 18f, Colors.ACCENT)
    private val time = context.label("", 25f, Colors.TEXT)

    init {
        gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Colors.BAR)
        setPadding(context.dp(8), 0, context.dp(28), 0)
        addView(back, LayoutParams(context.dp(64), MATCH_PARENT))
        addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = context.dp(12) })
        addView(usb)
        addView(time, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { leftMargin = context.dp(28) })
    }

    fun showTitle(name: String, canGoBack: Boolean) {
        title.text = name
        back.visibility = if (canGoBack) View.VISIBLE else View.GONE
    }

    fun refresh() {
        time.text = clockTime(context)
        val devices = (context.getSystemService(Context.USB_SERVICE) as? UsbManager)?.deviceList?.size ?: 0
        usb.visibility = if (devices > 0) View.VISIBLE else View.GONE
    }
}

fun clockTime(context: Context): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    return SimpleDateFormat(pattern, Locale.ENGLISH).format(Date())
}
