package dev.caraalink.youtube

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import app.mysaga.looks.Colors
import app.mysaga.looks.Fonts
import app.mysaga.looks.dp
import app.mysaga.looks.label
import app.mysaga.looks.onPress
import app.mysaga.looks.rounded

/** A keyboard of its own, because Android would show its keyboard on the phone and not on the car's screen. */
class SearchKeyboard(
    context: Context,
    /** What was typed before the keyboard was closed. */
    private var words: String,
    /** Called for each change, so the words are kept when the keyboard goes away. */
    private val onWords: (String) -> Unit,
    private val onSearch: (String) -> Unit,
    private val onClose: () -> Unit,
) : LinearLayout(context) {
    private val field = context.label("", 26, Colors.TEXT).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = context.rounded(KEY, 16)
        setPadding(context.dp(20), 0, context.dp(20), 0)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.START // the last letters are the ones being typed
    }

    init {
        orientation = VERTICAL
        background = context.rounded(YouTubePage.DARK, 28)
        isClickable = true // touches must not fall through to the videos
        val edge = context.dp(14)
        setPadding(edge, edge, edge, edge)
        row(1.1f) {
            addView(field, LayoutParams(0, MATCH_PARENT, 7f).apply { setMargins(gap, gap, gap, gap) })
            key("Close", 2f) { onClose() }
        }
        for (letters in listOf("1234567890", "qwertyuiop", "asdfghjkl")) row(1f) { letters.forEach { type(it) } }
        row(1f) {
            "zxcvbnm".forEach { type(it) }
            key("Delete", 2f) { write(words.dropLast(1)) }
        }
        row(1f) {
            key("Clear", 2f) { write("") }
            key("Space", 5f) { if (words.isNotEmpty()) write("$words ") }
            key("Search", 3f, YouTubePage.RED) { if (words.isNotBlank()) onSearch(words) }
        }
        write(words)
    }

    private val gap get() = context.dp(4)

    private fun write(new: String) {
        words = new.take(80)
        field.text = words.ifEmpty { "Search YouTube" }
        onWords(words)
        field.setTextColor(if (words.isEmpty()) Colors.MUTED else Colors.TEXT)
    }

    private fun row(tall: Float, fill: LinearLayout.() -> Unit) =
        addView(LinearLayout(context).apply(fill), LayoutParams(MATCH_PARENT, 0, tall))

    private fun LinearLayout.type(letter: Char) = key(letter.toString(), 1f) { write(words + letter) }

    private fun LinearLayout.key(name: String, wide: Float, color: Int = KEY, press: () -> Unit) {
        addView(context.label(name, if (name.length == 1) 28 else 21, Colors.TEXT, Fonts.title).apply {
            gravity = Gravity.CENTER
            background = context.rounded(color, 14)
            onPress(press)
        }, LayoutParams(0, MATCH_PARENT, wide).apply { setMargins(gap, gap, gap, gap) })
    }

    private companion object {
        val KEY = Color.parseColor("#2E2E32")
    }
}
