package app.mysaga.looks

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.View
import android.view.ViewGroup

/** A look for the home screen: a wallpaper, and the same picture already blurred for the glass. */
enum class Theme(val title: String, val wallpaper: Int, val blurred: Int) {
    AURORA("Aurora", R.drawable.wallpaper, R.drawable.wallpaper_soft),
    MIDNIGHT("Midnight", R.drawable.wallpaper_midnight, R.drawable.wallpaper_midnight_soft),
    OCEAN("Ocean", R.drawable.wallpaper_ocean, R.drawable.wallpaper_ocean_soft),
    FOREST("Forest", R.drawable.wallpaper_forest, R.drawable.wallpaper_forest_soft),
    SUNSET("Sunset", R.drawable.wallpaper_desert, R.drawable.wallpaper_desert_soft),
    RACING("Racing", R.drawable.wallpaper_racing, R.drawable.wallpaper_racing_soft);

    companion object {
        /** The theme on screen now. After changing it, call [repaint] on what is already drawn. */
        var current = AURORA

        /** An unknown name, such as one from a newer version, gives the first theme. */
        fun named(name: String?) = entries.find { it.name == name } ?: AURORA
    }
}

/** The blurred wallpaper of the current theme. Only one is kept in memory. */
internal object BlurredWallpaper {
    private var picture: Bitmap? = null
    private var of: Theme? = null

    fun get(context: Context): Bitmap {
        val theme = Theme.current
        picture?.takeIf { of == theme }?.let { return it }
        return BitmapFactory.decodeResource(context.resources, theme.blurred).also {
            picture = it
            of = theme
        }
    }
}

/** Draws the view and everything in it again, so its glass takes on the new theme. */
fun View.repaint() {
    invalidate()
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).repaint()
}
