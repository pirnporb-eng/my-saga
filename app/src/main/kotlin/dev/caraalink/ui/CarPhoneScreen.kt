package dev.caraalink.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.caraalink.R
import dev.caraalink.carphone.CarPhoneHealth
import dev.caraalink.carphone.CarPhoneService
import dev.caraalink.carphone.CarPhoneSnapshot.Step
import dev.caraalink.carphone.CarPhoneState
import dev.caraalink.settings.AppSettings

@Composable
private fun rememberCelsius(): Int? {
    val context = LocalContext.current
    var celsius by remember { mutableStateOf<Int?>(null) }
    DisposableEffect(Unit) {
        fun read(intent: Intent?) { intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)?.takeIf { it > 0 }?.let { celsius = it / 10 } }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) = read(intent)
        }
        read(ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED))
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return celsius
}

/** Home of the phone that stays in the car. It has nothing to operate, it only says how things are. */
@Composable
fun CarPhoneScreen(onNormalPhone: () -> Unit, onNewCode: () -> Unit) {
    val context = LocalContext.current
    val own = remember { AppSettings.carPhoneFor(context)?.name.orEmpty() }
    val state by CarPhoneState.now.collectAsState()
    val celsius = rememberCelsius()
    val warning = rememberVectorPainter(Icons.Rounded.Warning)
    val car = painterResource(R.drawable.ic_car)
    var leaving by remember { mutableStateOf(false) }
    // The driver's own phone can end the link too, and then this page has nothing left to say.
    LaunchedEffect(state) { if (AppSettings.carPhoneFor(context) == null) onNormalPhone() }
    BackHandler { leaving = true }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.carphone_leave_title)) },
            text = { Text(stringResource(R.string.carphone_leave_body)) },
            confirmButton = {
                TextButton(onClick = {
                    leaving = false
                    AppSettings.setCarPhoneFor(context, null)
                    context.startService(CarPhoneService.tell(context, CarPhoneService.ACTION_STOP))
                    onNormalPhone()
                }) { Text(stringResource(R.string.carphone_unlink)) }
            },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    PageScaffold(stringResource(R.string.app_name), { leaving = true }) {
        if (celsius != null && celsius >= CarPhoneHealth.HOT_CELSIUS) {
            StatusPanel(Tone.ALERT, warning, stringResource(R.string.carphone_hot_title), stringResource(R.string.carphone_hot_body, celsius))
        }
        when {
            state.wifiOff -> {
                StatusPanel(Tone.ALERT, painterResource(R.drawable.ic_wifi), stringResource(R.string.home_wifi_off_title), stringResource(R.string.carphone_wifi_body))
                MainButton(stringResource(R.string.home_wifi_settings), { context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) })
            }
            state.isTest && state.step != Step.WORKING -> StatusPanel(Tone.BUSY, painterResource(R.drawable.ic_devices), state.code.orEmpty().toList().joinToString(" "),
                stringResource(if (state.step == Step.LINKED) R.string.carphone_test_type else R.string.carphone_test_wait, own))
            state.step == Step.WORKING -> StatusPanel(Tone.GOOD, car, stringResource(R.string.carphone_working_title), stringResource(R.string.carphone_working_body, own))
            state.step == Step.LINKED -> StatusPanel(Tone.BUSY, car, stringResource(R.string.carphone_linked_title), stringResource(R.string.carphone_linked_body))
            state.step == Step.WAITING -> StatusPanel(Tone.BUSY, car, stringResource(R.string.carphone_waiting_title), stringResource(R.string.carphone_waiting_body, own))
            state.step == Step.CAR_TROUBLE -> StatusPanel(Tone.ALERT, warning, stringResource(R.string.carphone_trouble_title), stringResource(R.string.carphone_trouble_body))
            else -> StatusPanel(Tone.NEUTRAL, painterResource(R.drawable.ic_usb), stringResource(R.string.carphone_idle_title), stringResource(R.string.carphone_idle_body))
        }
        Group(
            { shape ->
                GroupRow(shape, painterResource(R.drawable.ic_wifi), stringResource(R.string.carphone_link_row, own),
                    state.delayMs?.let { stringResource(if (it < 20) R.string.carphone_link_good else R.string.carphone_link_slow, it) } ?: stringResource(R.string.state_not_connected))
            },
            { shape -> BatteryRow(shape, onCable = state.step == Step.WORKING) },
            { shape ->
                GroupRow(shape, painterResource(R.drawable.ic_tune), stringResource(R.string.carphone_heat_row),
                    celsius?.let { stringResource(if (it < CarPhoneHealth.HOT_CELSIUS) R.string.carphone_heat_fine else R.string.carphone_heat_hot, it) } ?: "–")
            },
        )
        if (state.isTest) {
            MainButton(stringResource(R.string.home_stop), { context.startService(CarPhoneService.tell(context, CarPhoneService.ACTION_STOP)) }, tonal = true)
        } else if (state.step == Step.IDLE) {
            QuietButton(stringResource(R.string.computer_title), { context.startForegroundService(CarPhoneService.tell(context, CarPhoneService.ACTION_TEST)) })
        }
        // While the car's cable is in, linking again would cut the drive.
        if (state.isTest || state.step == Step.IDLE) QuietButton(stringResource(R.string.carphone_new_code), onNewCode)
        QuietButton(stringResource(R.string.carphone_normal), { leaving = true })
        SendLogsLink()
        Spacer(Modifier.height(16.dp))
    }
}
