package dev.caraalink.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.caraalink.settings.AppSettings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import dev.caraalink.R
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.graphics.Shape
import dev.caraalink.wireless.RememberedCar

@Composable
fun SettingsScreen(updater: dev.caraalink.update.Updater, onBack: () -> Unit, onHelp: () -> Unit, onAbout: () -> Unit, onAdvanced: () -> Unit, onComputer: () -> Unit, onLink: () -> Unit) {
    val context = LocalContext.current
    PageScaffold(stringResource(R.string.settings), onBack) {
        WirelessCarRow()
        Group({ shape ->
            GroupRow(shape, painterResource(R.drawable.ic_wifi), stringResource(R.string.link_title),
                AppSettings.linkedCarPhone(context)?.let { stringResource(R.string.link_row_on, it.name) } ?: stringResource(R.string.link_row_off), onClick = onLink)
        })
        Group(
            { shape -> SongNamesRow(shape) },
            { shape -> TypingRow(shape) },
            { shape -> BestPictureRow(shape) },
            { shape ->
                GroupRow(shape, painterResource(R.drawable.ic_devices), stringResource(R.string.computer_title), stringResource(R.string.computer_row_body), onClick = onComputer)
            },
        )
        Group(
            { shape -> GroupRow(shape, painterResource(R.drawable.ic_help), stringResource(R.string.help), onClick = onHelp) },
            { shape -> GroupRow(shape, rememberVectorPainter(Icons.Rounded.Info), stringResource(R.string.settings_about), onClick = onAbout) },
            { shape ->
                GroupRow(shape, painterResource(R.drawable.ic_tune), stringResource(R.string.settings_advanced), stringResource(R.string.settings_advanced_sub), onClick = onAdvanced)
            },
        )
        CarThemePicker()
        TripNumbers()
        UpdateGroup(updater)
    }
}

/** The remembered car, with Forget; hidden when there is none. */
@Composable
private fun WirelessCarRow() {
    val context = LocalContext.current
    var car by remember { mutableStateOf(AppSettings.wirelessCar(context)) }
    val name = car?.name ?: return
    Group({ shape ->
        GroupRow(
            shape, painterResource(R.drawable.ic_car), stringResource(R.string.settings_wireless_car), name,
            trailing = {
                FilledTonalButton(onClick = {
                    AppSettings.setWirelessCar(context, null)
                    car = null
                }) { Text(stringResource(R.string.settings_forget)) }
            },
        )
    })
}

@Composable
private fun BestPictureRow(shape: Shape) {
    val context = LocalContext.current
    var on by remember { mutableStateOf(AppSettings.bestPicture(context)) }
    GroupRow(
        shape,
        painterResource(R.drawable.ic_tune),
        stringResource(R.string.best_picture),
        stringResource(if (on) R.string.best_picture_on else R.string.best_picture_off),
        trailing = { CheckSwitch(on) },
        onClick = {
            on = !on
            AppSettings.setBestPicture(context, on)
        },
    )
}

/** Off by default. Turning it on asks once, because it lifts every lock while moving except the one for video. */
@Composable
private fun TypingRow(shape: Shape) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(AppSettings.unlockWhileMoving(context)) }
    var asking by remember { mutableStateOf(false) }
    GroupRow(
        shape,
        painterResource(R.drawable.ic_keyboard),
        stringResource(R.string.settings_typing),
        stringResource(if (allowed) R.string.settings_typing_on else R.string.settings_typing_off),
        trailing = { CheckSwitch(allowed) },
        onClick = {
            if (allowed) {
                AppSettings.setUnlockWhileMoving(context, false)
                allowed = false
            } else {
                asking = true
            }
        },
    )
    if (asking) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.settings_typing_ask_title)) },
            text = { Text(stringResource(R.string.settings_typing_ask_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    AppSettings.setUnlockWhileMoving(context, true)
                    allowed = true
                    asking = false
                }) { Text(stringResource(R.string.settings_typing_allow)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
