package dev.caraalink.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.computer.ComputerLink
import dev.caraalink.connection.CarLink
import dev.caraalink.service.UsbLinkForegroundService

private fun tell(context: Context, action: String) = Intent(context, UsbLinkForegroundService::class.java).setAction(action)

/** Shows the code for the car simulator on a Windows computer. */
@Composable
fun ComputerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val connection = rememberConnection()
    val code = connection.computerCode
    val connected = connection.link == CarLink.COMPUTER && connection.phase.isCarConnected()
    PageScaffold(stringResource(R.string.computer_title), onBack) {
        when {
            connection.link == CarLink.CABLE || connection.link == CarLink.WIRELESS ->
                StatusPanel(Tone.ALERT, painterResource(R.drawable.ic_car), stringResource(R.string.computer_car_title), stringResource(R.string.computer_car_body))
            code == null -> {
                StatusPanel(Tone.NEUTRAL, painterResource(R.drawable.ic_devices), stringResource(R.string.computer_off_title), stringResource(R.string.computer_off_body))
                MainButton(stringResource(R.string.computer_start), { context.startForegroundService(tell(context, UsbLinkForegroundService.ACTION_START_COMPUTER)) })
            }
            connected -> {
                StatusPanel(Tone.GOOD, painterResource(R.drawable.ic_devices), stringResource(R.string.computer_on_title), stringResource(R.string.computer_on_body))
                MainButton(stringResource(R.string.home_stop), { context.startService(tell(context, UsbLinkForegroundService.ACTION_STOP)) }, tonal = true)
            }
            else -> {
                StatusPanel(Tone.BUSY, painterResource(R.drawable.ic_devices), code.toList().joinToString(" "), stringResource(R.string.computer_code_body))
                Group(
                    { shape -> GroupRow(shape, null, "1", stringResource(R.string.computer_step_wifi)) },
                    { shape -> GroupRow(shape, null, "2", stringResource(R.string.computer_step_open)) },
                    { shape -> GroupRow(shape, null, "3", stringResource(R.string.computer_step_code)) },
                )
                ComputerLink.phoneAddress()?.let {
                    Text(stringResource(R.string.computer_address, it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                MainButton(stringResource(R.string.home_stop), { context.startService(tell(context, UsbLinkForegroundService.ACTION_STOP)) }, tonal = true)
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}
