package dev.caraalink.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import dev.caraalink.R
import dev.caraalink.home.PhoneMusic

/** True when My Saga may see which song plays. Checked again each time the app comes back on screen. */
@Composable
fun rememberSongAccess(): Boolean {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var allowed by remember { mutableStateOf(PhoneMusic.mayKnowSongs(context)) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { allowed = PhoneMusic.mayKnowSongs(context) }
    }
    return allowed
}

/** Says why the access is needed before it opens Android's own screen for it. */
@Composable
fun SongNamesRow(shape: Shape, highlight: Boolean = false) {
    val context = LocalContext.current
    val allowed = rememberSongAccess()
    var asking by remember { mutableStateOf(false) }
    GroupRow(
        shape,
        painterResource(R.drawable.ic_music),
        stringResource(R.string.songs_title),
        stringResource(if (allowed) R.string.songs_on else R.string.songs_off),
        highlight = highlight,
        onClick = { if (allowed) openAccessList(context) else asking = true },
    )
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.songs_title)) },
            text = { Text(stringResource(R.string.songs_ask)) },
            confirmButton = {
                TextButton(onClick = { asking = false; openAccessList(context) }) { Text(stringResource(R.string.songs_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { openAppInfo(context) }) { Text(stringResource(R.string.songs_app_info)) }
            },
        )
    }
}

private fun openAccessList(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
}

private fun openAppInfo(context: Context) {
    val address = Uri.fromParts("package", context.packageName, null)
    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, address)) }
}
