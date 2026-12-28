package dev.caraalink.ui

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import dev.caraalink.R
import dev.caraalink.drive.TripMeter
import dev.caraalink.drive.Trips
import java.util.Locale

/** Lets the driver type in what the car's own dashboard says. My Saga counts on from there. */
@Composable
fun TripNumbers() {
    val context = LocalContext.current
    var trips by remember { mutableStateOf(TripMeter.trips(context)) }
    fun save(km: Double, how: Trips.(Double) -> Trips) {
        TripMeter.change(context) { it.how(km * 1000) }
        trips = TripMeter.trips(context)
    }
    SectionHeader(stringResource(R.string.trips_title), stringResource(R.string.trips_body))
    Group(
        { shape -> NumberRow(shape, stringResource(R.string.trips_odometer), trips.odometer) { km -> save(km) { copy(odometer = it) } } },
        { shape -> NumberRow(shape, "Trip A", trips.a) { km -> save(km) { copy(a = it) } } },
        { shape -> NumberRow(shape, "Trip B", trips.b) { km -> save(km) { copy(b = it) } } },
    )
}

@Composable
private fun NumberRow(shape: Shape, name: String, metres: Double?, save: (km: Double) -> Unit) {
    var typed by remember { mutableStateOf<String?>(null) } // null while the question is closed
    GroupRow(
        shape,
        painterResource(R.drawable.ic_car),
        name,
        metres?.let { String.format(Locale.ENGLISH, "%,.1f km", it / 1000) } ?: stringResource(R.string.trips_not_set),
        onClick = { typed = "" },
    )
    val answer = typed ?: return
    val km = kilometres(answer)
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { field.requestFocus() } // the keyboard is there at once
    AlertDialog(
        onDismissRequest = { typed = null },
        title = { Text(name) },
        text = {
            OutlinedTextField(
                answer,
                onValueChange = { typed = it.take(9) },
                label = { Text(stringResource(R.string.trips_ask)) },
                modifier = Modifier.focusRequester(field),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = {
            TextButton(enabled = km != null, onClick = {
                km?.let(save)
                typed = null
            }) { Text(stringResource(R.string.trips_save)) }
        },
        dismissButton = { TextButton(onClick = { typed = null }) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Null when it isn't a distance a car can have. Some keyboards give a comma for the decimals. */
internal fun kilometres(typed: String): Double? =
    typed.trim().replace(',', '.').takeIf { it.matches(Regex("""\d{1,7}(\.\d?)?""")) }?.toDoubleOrNull()
