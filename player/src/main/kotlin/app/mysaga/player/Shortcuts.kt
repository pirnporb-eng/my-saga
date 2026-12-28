package app.mysaga.player

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.MediaStore

/**
 * Which app opens for Music and Phone. Android is asked for its usual one first.
 * When there is none, or it is the wrong one, any other app can be chosen, and the choice is remembered.
 */
class Shortcuts(context: Context, private val apps: Apps) {
    private val saved = context.getSharedPreferences("shortcuts", Context.MODE_PRIVATE)

    fun open(shortcut: Shortcut): Boolean {
        val chosen = saved.getString(shortcut.name, null)?.let(ComponentName::unflattenFromString)
        if (chosen != null && apps.open(chosen)) return true
        return shortcut.usual().any(apps::open)
    }

    fun choose(shortcut: Shortcut, app: App) {
        saved.edit().putString(shortcut.name, app.component.flattenToString()).apply()
    }
}

enum class Shortcut(val title: String) {
    MUSIC("Music") {
        @Suppress("DEPRECATION") // Older music apps only know this one.
        override fun usual() = listOf(
            Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC),
            Intent(MediaStore.INTENT_ACTION_MUSIC_PLAYER),
        )
    },
    PHONE("Phone") {
        override fun usual() = listOf(Intent(Intent.ACTION_DIAL))
    };

    abstract fun usual(): List<Intent>
}
