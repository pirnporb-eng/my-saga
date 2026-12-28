package dev.caraalink.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import dev.caraalink.R
import dev.caraalink.meter.MeterFeed
import dev.caraalink.meter.MeterView
import dev.caraalink.settings.AppSettings

/** The phone page for the meter: a preview of what the car shows, and where its numbers come from. */
@Composable
fun MeterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var demo by remember { mutableStateOf(AppSettings.meterDemo(context)) }
    var meterFirst by remember { mutableStateOf(AppSettings.meterFirst(context)) }
    var adapter by remember { mutableStateOf(AppSettings.obdAdapter(context)) }

    // Read the car (or the demo) only while this page is open.
    DisposableEffect(Unit) {
        val user = Any()
        MeterFeed.start(context, user)
        onDispose { MeterFeed.stop(user) }
    }

    val chooseAdapter = {
        pickBluetoothDevice(context, R.string.meter_adapter, R.string.meter_adapter_none) { chosen ->
            AppSettings.setObdAdapter(context, chosen)
            adapter = chosen
            MeterFeed.restart(context)
        }
    }
    val askBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) chooseAdapter() }

    PageScaffold(stringResource(R.string.meter_title), onBack) {
        AndroidView(
            factory = { MeterView(it) },
            modifier = Modifier.fillMaxWidth().aspectRatio(1024f / 600f).clip(MaterialTheme.shapes.large),
        )
        Group(
            { shape ->
                GroupRow(
                    shape, painterResource(R.drawable.ic_tune), stringResource(R.string.meter_demo),
                    stringResource(if (demo) R.string.meter_demo_on else R.string.meter_demo_off),
                    trailing = { CheckSwitch(demo) },
                    onClick = {
                        demo = !demo
                        AppSettings.setMeterDemo(context, demo)
                        MeterFeed.restart(context)
                    },
                )
            },
            { shape ->
                GroupRow(
                    shape, painterResource(R.drawable.ic_bluetooth), stringResource(R.string.meter_adapter),
                    adapter?.name ?: stringResource(R.string.meter_adapter_choose),
                    onClick = {
                        val needsAsk = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
                        if (needsAsk) askBluetooth.launch(Manifest.permission.BLUETOOTH_CONNECT) else chooseAdapter()
                    },
                )
            },
            { shape ->
                GroupRow(
                    shape, painterResource(R.drawable.ic_car), stringResource(R.string.meter_first),
                    stringResource(if (meterFirst) R.string.meter_first_on else R.string.meter_first_off),
                    trailing = { CheckSwitch(meterFirst) },
                    onClick = {
                        meterFirst = !meterFirst
                        AppSettings.setMeterFirst(context, meterFirst)
                    },
                )
            },
        )
    }
}
