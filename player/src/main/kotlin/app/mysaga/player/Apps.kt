package app.mysaga.player

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Drawable
import android.widget.Toast

/** Another app on the player. */
class App(val name: String, val icon: Drawable, val component: ComponentName)

/** Finds the other apps on the player, and opens them. */
class Apps(private val activity: Activity) {
    private val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    /** Slow, because it reads every name and icon. Don't call it from the screen's own thread. */
    fun find(): List<App> {
        val packages = activity.packageManager
        return packages.queryIntentActivities(launchable, 0)
            .filter { it.activityInfo.packageName != activity.packageName }
            .map {
                val component = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                App(it.loadLabel(packages).toString(), it.loadIcon(packages), component)
            }
            .sortedBy { it.name.lowercase() }
    }

    fun open(component: ComponentName): Boolean = open(Intent(launchable).setComponent(component))

    fun open(intent: Intent): Boolean =
        try {
            activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (error: RuntimeException) { // Not found, or the player doesn't allow it
            false
        }

    fun sayItFailed() = Toast.makeText(activity, "This can't be opened on this player", Toast.LENGTH_LONG).show()
}
