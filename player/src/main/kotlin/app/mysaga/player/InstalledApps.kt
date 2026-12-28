package app.mysaga.player

import android.app.Activity
import android.content.Intent
import android.widget.Toast

/** Finds the other apps on the player. The player's own home screen hides added apps. */
class InstalledApps(private val activity: Activity, private val icons: Icons) {

    /** Slow, because it reads every name and icon. Don't call it from the screen's own thread. */
    fun find(): List<Item> {
        val packages = activity.packageManager
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packages.queryIntentActivities(launchable, 0)
            .filter { it.activityInfo.packageName != activity.packageName }
            .map { app ->
                val open = Intent(launchable)
                    .setClassName(app.activityInfo.packageName, app.activityInfo.name)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val id = "${app.activityInfo.packageName}/${app.activityInfo.name}"
                Item(id, app.loadLabel(packages).toString(), icons.app(app.loadIcon(packages))) { start(open) }
            }
            .sortedBy { it.name.lowercase() }
    }

    private fun start(open: Intent) {
        try {
            activity.startActivity(open)
        } catch (error: RuntimeException) { // Not found, or the player doesn't allow it
            Toast.makeText(activity, "This app can't be opened", Toast.LENGTH_LONG).show()
        }
    }
}
