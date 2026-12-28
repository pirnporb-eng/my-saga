package app.mysaga.player

import android.content.Context

/** Remembers the layout after the player is switched off. */
class LayoutStore(context: Context) {
    private val saved = context.getSharedPreferences("layout", Context.MODE_PRIVATE)

    fun load(): Layout? {
        val home = saved.getString("home", null) ?: return null
        return Layout(split(home), split(saved.getString("bar", null).orEmpty()))
    }

    fun save(layout: Layout) {
        saved.edit()
            .putString("home", layout.home.joinToString("\n"))
            .putString("bar", layout.bar.joinToString("\n"))
            .apply()
    }

    private fun split(text: String) = text.split("\n").filter { it.isNotEmpty() }
}
