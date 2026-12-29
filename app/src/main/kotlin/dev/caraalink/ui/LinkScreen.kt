package dev.caraalink.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.caraalink.R
import dev.caraalink.carphone.CarPhoneService
import dev.caraalink.carphone.CarPhoneSnapshot
import dev.caraalink.carphone.CarPhoneState
import dev.caraalink.carphone.OwnPhonePairing
import dev.caraalink.connection.CarLink
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.service.UsbLinkForegroundService
import dev.caraalink.settings.AppSettings
import dev.caraalink.wireless.RememberedCar

/** Looks for the linked phone in the car. */
fun startCarPhoneLink(context: Context) {
    context.startForegroundService(Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_START_CAR_PHONE))
}

fun mayUseNearby(context: Context) = context.checkSelfPermission(NEARBY_PERMISSION) == PackageManager.PERMISSION_GRANTED

private enum class LinkPart { CHOOSE, CAR, OWN }

/** Links a spare phone that stays in the car with the driver's own phone. Runs on both. */
@Composable
fun LinkScreen(onBack: () -> Unit, onIsCarPhone: () -> Unit) {
    val context = LocalContext.current
    var linked by remember { mutableStateOf(AppSettings.linkedCarPhone(context)) }
    var part by rememberSaveable { mutableStateOf(if (linked != null) LinkPart.OWN else if (AppSettings.carPhoneFor(context) != null) LinkPart.CAR else LinkPart.CHOOSE) }
    var forgotten by rememberSaveable { mutableStateOf<String?>(null) }
    var refused by remember { mutableStateOf(false) }
    var wanted by remember { mutableStateOf<LinkPart?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (mayUseNearby(context)) wanted?.let { part = it } else refused = true
    }
    val choose = { next: LinkPart ->
        wanted = next
        val needed = buildList {
            add(NEARBY_PERMISSION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) part = next else ask.launch(needed.toTypedArray())
    }
    val leave = {
        if (part == LinkPart.CHOOSE || linked != null || AppSettings.carPhoneFor(context) != null) onBack() else part = LinkPart.CHOOSE
    }
    BackHandler { leave() }
    PageScaffold(stringResource(R.string.link_title), leave) {
        when (part) {
            LinkPart.CHOOSE -> {
                if (refused) {
                    StatusPanel(Tone.ALERT, rememberVectorPainter(Icons.Rounded.Warning), stringResource(R.string.link_permission_title), stringResource(R.string.link_permission_body))
                    MainButton(stringResource(R.string.link_permission_button), {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    })
                }
                forgotten?.let {
                    StatusPanel(Tone.NEUTRAL, painterResource(R.drawable.ic_devices), stringResource(R.string.link_forgotten_title), stringResource(R.string.link_forgotten_body, it))
                }
                Group(
                    { shape -> GroupRow(shape, painterResource(R.drawable.ic_car), stringResource(R.string.link_car_row), stringResource(R.string.link_car_body)) { choose(LinkPart.CAR) } },
                    { shape -> GroupRow(shape, painterResource(R.drawable.ic_devices), stringResource(R.string.link_own_row), stringResource(R.string.link_own_body)) { choose(LinkPart.OWN) } },
                )
                Text(stringResource(R.string.link_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            LinkPart.CAR -> ShowCode(onDone = onIsCarPhone, onCancel = leave)
            LinkPart.OWN -> {
                val phone = linked
                if (phone == null) {
                    TypeCode(onLinked = { linked = AppSettings.linkedCarPhone(context) })
                } else {
                    StatusPanel(Tone.GOOD, rememberVectorPainter(Icons.Rounded.Check), stringResource(R.string.link_done_title), stringResource(R.string.link_done_body))
                    Group(
                        { shape -> GroupRow(shape, painterResource(R.drawable.ic_devices), phone.name, stringResource(R.string.link_stays)) },
                        { shape -> StartWithBluetooth(shape) },
                    )
                    MainButton(stringResource(R.string.link_done), onBack)
                    MainButton(stringResource(R.string.link_forget), {
                        // First forget: the service tells the car phone about it while it closes the link.
                        AppSettings.setLinkedCarPhone(context, null)
                        context.startService(Intent(context, UsbLinkForegroundService::class.java).setAction(UsbLinkForegroundService.ACTION_STOP))
                        forgotten = phone.name
                        AppSettings.setAutoStartDevice(context, null)
                        linked = null
                        part = LinkPart.CHOOSE
                    }, tonal = true)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ShowCode(onDone: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val state by CarPhoneState.now.collectAsState()
    var hadCode by remember { mutableStateOf(false) }
    if (state.step == CarPhoneSnapshot.Step.PAIRING && !hadCode) SideEffect { hadCode = true }
    DisposableEffect(Unit) {
        context.startForegroundService(CarPhoneService.tell(context, CarPhoneService.ACTION_PAIR))
        onDispose { if (CarPhoneState.now.value.step == CarPhoneSnapshot.Step.PAIRING) context.startService(CarPhoneService.tell(context, CarPhoneService.ACTION_STOP)) }
    }
    when {
        state.step == CarPhoneSnapshot.Step.PAIRED -> {
            StatusPanel(Tone.GOOD, rememberVectorPainter(Icons.Rounded.Check), stringResource(R.string.link_done_title), stringResource(R.string.link_car_done_body))
            MainButton(stringResource(R.string.link_done), {
                CarPhoneState.now.value = CarPhoneSnapshot()
                onDone()
            })
        }
        state.wifiOff -> WifiOff()
        hadCode && state.step == CarPhoneSnapshot.Step.IDLE -> {
            StatusPanel(Tone.NEUTRAL, painterResource(R.drawable.ic_devices), stringResource(R.string.link_code_over_title), stringResource(R.string.link_code_over_body))
            MainButton(stringResource(R.string.carphone_new_code), { context.startForegroundService(CarPhoneService.tell(context, CarPhoneService.ACTION_PAIR)) })
            MainButton(stringResource(R.string.cancel), onCancel, tonal = true)
        }
        else -> {
            StatusPanel(Tone.BUSY, painterResource(R.drawable.ic_devices), state.code?.takeIf { state.step == CarPhoneSnapshot.Step.PAIRING }?.toList()?.joinToString(" ") ?: "…", stringResource(R.string.link_code_body))
            MainButton(stringResource(R.string.cancel), onCancel, tonal = true)
        }
    }
}

@Composable
private fun WifiOff() {
    val context = LocalContext.current
    StatusPanel(Tone.ALERT, painterResource(R.drawable.ic_wifi), stringResource(R.string.home_wifi_off_title), stringResource(R.string.carphone_wifi_body))
    MainButton(stringResource(R.string.home_wifi_settings), { context.startActivity(Intent(Settings.Panel.ACTION_WIFI)) })
}

@Composable
private fun TypeCode(onLinked: () -> Unit) {
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf("") }
    var running by remember { mutableStateOf<OwnPhonePairing?>(null) }
    var problem by remember { mutableStateOf<OwnPhonePairing.Result?>(null) }
    DisposableEffect(Unit) { onDispose { running?.cancel() } }
    val connect = {
        problem = null
        running = OwnPhonePairing(
            context.applicationContext, code, AppSettings.phoneName(context), DiagnosticLogger(context.applicationContext, "wireless")::log,
            store = { AppSettings.setLinkedCarPhone(context.applicationContext, it) },
            onDone = { result ->
                running = null
                if (result == OwnPhonePairing.Result.LINKED) onLinked() else { problem = result; code = "" }
            },
        ).also { it.start() }
    }
    if (rememberConnection().link != CarLink.NONE) {
        StatusPanel(Tone.ALERT, painterResource(R.drawable.ic_car), stringResource(R.string.computer_car_title), stringResource(R.string.link_busy_body))
        return
    }
    val waiting = running != null
    when (problem) {
        OwnPhonePairing.Result.WIFI_OFF -> WifiOff()
        OwnPhonePairing.Result.WRONG_CODE -> StatusPanel(Tone.ALERT, painterResource(R.drawable.ic_devices), stringResource(R.string.link_wrong_title), stringResource(R.string.link_type_body))
        OwnPhonePairing.Result.NOT_FOUND -> StatusPanel(Tone.ALERT, painterResource(R.drawable.ic_devices), stringResource(R.string.link_not_found_title), stringResource(R.string.link_not_found_body))
        else -> StatusPanel(
            if (waiting) Tone.BUSY else Tone.NEUTRAL, painterResource(R.drawable.ic_devices),
            stringResource(if (waiting) R.string.link_linking_title else R.string.link_type_title),
            stringResource(if (waiting) R.string.link_linking_body else R.string.link_type_body),
        )
    }
    OutlinedTextField(
        value = code,
        onValueChange = { typed -> if (!waiting) code = typed.filter { it in '0'..'9' }.take(4) },
        enabled = !waiting,
        singleLine = true,
        textStyle = MaterialTheme.typography.headlineLarge.copy(textAlign = TextAlign.Center, letterSpacing = 12.sp, fontWeight = FontWeight.SemiBold),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        label = { Text(stringResource(R.string.link_code_label)) },
        modifier = Modifier.fillMaxWidth(),
    )
    if (waiting) {
        MainButton(stringResource(R.string.cancel), { running?.cancel(); running = null }, tonal = true)
    } else {
        MainButton(stringResource(R.string.link_connect), { if (code.length == 4) connect() }, tonal = code.length < 4)
    }
}

/** The car's Bluetooth connecting means that a drive starts. */
@SuppressLint("MissingPermission")
@Composable
private fun StartWithBluetooth(shape: androidx.compose.ui.graphics.Shape) {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(AppSettings.autoStartDevice(context)) }
    var asking by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) asking = true }
    GroupRow(
        shape, painterResource(R.drawable.ic_bluetooth), stringResource(R.string.link_auto_title),
        chosen?.let { stringResource(R.string.link_auto_on, it.name) } ?: stringResource(R.string.link_auto_off),
        trailing = { CheckSwitch(chosen != null) },
        onClick = {
            when {
                chosen != null -> { AppSettings.setAutoStartDevice(context, null); chosen = null }
                Build.VERSION.SDK_INT >= 31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED ->
                    ask.launch(Manifest.permission.BLUETOOTH_CONNECT)
                else -> asking = true
            }
        },
    )
    if (asking) {
        val devices = remember {
            runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices }.getOrNull().orEmpty()
                .map { RememberedCar(it.name ?: it.address, it.address) }.sortedBy { it.name.lowercase() }
        }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.link_auto_pick)) },
            text = {
                androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (devices.isEmpty()) Text(stringResource(R.string.link_auto_none))
                    devices.forEach { device ->
                        androidx.compose.material3.TextButton(onClick = {
                            AppSettings.setAutoStartDevice(context, device)
                            chosen = device
                            asking = false
                        }, modifier = Modifier.fillMaxWidth()) { Text(device.name) }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { asking = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
