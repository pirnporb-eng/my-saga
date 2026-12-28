package dev.caraalink.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.caraalink.R
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionStateHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException

/** What the update is doing now. */
enum class UpdateStep { WAITING, DOWNLOADING, INSTALLING }

/** Finds a new version and installs it when the driver taps Update. The screens show what is in here. */
class Updater(
    private val context: Context,
    private val scope: CoroutineScope,
    private val check: UpdateCheck = UpdateCheck(context),
    private val installer: UpdateInstaller = UpdateInstaller(context),
) {
    val installedVersion: String = check.installedVersion

    var newVersion by mutableStateOf(check.lastFound())
        private set
    var step by mutableStateOf(UpdateStep.WAITING)
        private set
    var progress by mutableStateOf(0f)
        private set

    /** The text (a string resource) for a problem, or for the answer to "Check for updates". */
    var message by mutableStateOf<Int?>(null)
        private set
    var isChecking by mutableStateOf(false)
        private set
    private var isHidden by mutableStateOf(false)

    /** The app waits for the update. Only after a failed try can it be put off, until the app is opened again. */
    val isNeeded: Boolean get() = newVersion != null && !isHidden

    /** The first time, Android asks the driver to allow installs from this app. */
    fun needsPermission(): Boolean = !installer.isAllowed()

    private var isWaitingForPermission = false
    private val isAppOpen = MutableStateFlow(false)
    private var job: Job? = null

    init {
        installer.removeDownload() // left over from the last update
    }

    fun onAppOpened() {
        isAppOpen.value = true
        if (isWaitingForPermission) {
            isWaitingForPermission = false
            if (installer.isAllowed()) update() else message = R.string.update_not_allowed
        } else if (step == UpdateStep.WAITING) {
            look(isAsked = false)
        }
    }

    fun onAppLeft() {
        isAppOpen.value = false
        isHidden = false
    }

    /** The button in Settings. */
    fun checkNow() {
        look(isAsked = true)
    }

    private fun look(isAsked: Boolean) {
        if (isChecking) return
        isChecking = true
        if (isAsked) message = null
        scope.launch {
            try {
                newVersion = check.findNewVersion()
                if (isAsked && newVersion == null) message = R.string.update_newest
            } catch (error: IOException) {
                // Nobody asked for the check when the app opens, so it stays quiet and tries again next time
                if (isAsked) message = R.string.update_check_failed
            }
            isChecking = false
        }
    }

    fun hide() {
        isHidden = true
    }

    fun update() {
        val version = newVersion ?: return
        if (step != UpdateStep.WAITING) return // tapped twice
        message = null
        if (isCarConnected()) {
            message = R.string.update_unplug // Installing closes the app, so the car screen would go off
            return
        }
        if (!installer.isAllowed()) {
            isWaitingForPermission = true
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return // goes on in onAppOpened, when the driver comes back
        }
        progress = 0f
        step = UpdateStep.DOWNLOADING
        job = scope.launch {
            message = try {
                downloadAndInstall(version)
            } catch (error: IOException) {
                R.string.update_download_failed
            }
            installer.removeDownload()
            step = UpdateStep.WAITING
        }
    }

    /** Gives a message when it did not work, or null when the driver said no. */
    private suspend fun downloadAndInstall(found: NewVersion): Int? {
        // The file on GitHub can be replaced after the card was shown, so ask for its size and fingerprint again
        val version = check.findDetails() ?: return R.string.update_gone
        if (version != found) newVersion = version
        installer.download(version) { progress = it }
        if (!installer.isRealUpdate()) return R.string.update_not_real
        if (isCarConnected()) return R.string.update_unplug // Plugged in while it was downloading
        step = UpdateStep.INSTALLING
        isAppOpen.first { it } // Android can only show its question while the app is open
        return when (installer.install()) {
            InstallResult.CANCELLED -> null
            InstallResult.FAILED -> R.string.update_install_failed
        }
    }

    private fun isCarConnected() = ConnectionStateHolder.snapshot.link != CarLink.NONE

    fun cancel() {
        job?.cancel()
        installer.removeDownload()
        step = UpdateStep.WAITING
    }
}
