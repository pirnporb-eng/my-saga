package dev.caraalink.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.parked.MapPicture
import dev.caraalink.parked.Parked
import dev.caraalink.parked.ParkedNotice
import dev.caraalink.parked.ParkedSpot
import dev.caraalink.parked.ParkedStore

/** The spot that is saved now. It follows every change, also a note typed in the notification. */
@Composable
private fun rememberSpot(): ParkedSpot? {
    val context = LocalContext.current
    var spot by remember { mutableStateOf(ParkedStore.spot(context)) }
    DisposableEffect(Unit) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> spot = ParkedStore.spot(context) }
        ParkedStore.prefs(context).registerOnSharedPreferenceChangeListener(listener)
        Parked.lookUp(context) // the phone may have had no internet before
        onDispose { ParkedStore.prefs(context).unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return spot
}

/** Where the car is, on the phone's home screen. Shows nothing until a spot is saved. */
@Composable
fun ParkedCard() {
    val context = LocalContext.current
    val spot = rememberSpot() ?: return
    var asking by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val map = remember(spot.time, spot.hasMap) {
        if (spot.hasMap) MapPicture.load(ParkedStore.picture(context), MapPicture.HEIGHT)?.asImageBitmap() else null
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.surfaceContainerHigh)) {
        if (map != null) Image(map, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(2f))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.parked_title), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            Text(Parked.whenParked(context, spot), style = MaterialTheme.typography.titleLarge)
            Parked.place(context, spot)?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant) }
            AssistChip(
                onClick = { asking = true },
                label = { Text(spot.note ?: stringResource(R.string.parked_note)) },
                trailingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, Modifier.size(18.dp)) },
            )
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Button(onClick = { open(context, spot) }, Modifier.weight(1f)) { Text(stringResource(R.string.parked_walk)) }
                FilledTonalIconButton(onClick = { runCatching { context.startActivity(Parked.shareIntent(context, spot)) } }) {
                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.parked_share_button))
                }
            }
        }
    }
    if (asking) NoteQuestion(spot.note.orEmpty(), close = { asking = false }) { note ->
        ParkedStore.setNote(context, note)
        ParkedStore.spot(context)?.let { ParkedNotice.update(context, it) }
    }
}

private fun open(context: Context, spot: ParkedSpot) {
    runCatching { context.startActivity(Parked.walkIntent(context, spot)) }
}

@Composable
private fun NoteQuestion(before: String, close: () -> Unit, save: (String) -> Unit) {
    var typed by remember { mutableStateOf(before) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.parked_note)) },
        text = { OutlinedTextField(typed, { typed = it.take(60) }, label = { Text(stringResource(R.string.parked_note_hint)) }, singleLine = true) },
        confirmButton = {
            TextButton(onClick = {
                save(typed)
                close()
            }) { Text(stringResource(R.string.trips_save)) }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Turns the feature on or off. */
@Composable
fun ParkedRow(shape: Shape) {
    val context = LocalContext.current
    var wanted by remember { mutableStateOf(ParkedStore.isWanted(context)) }
    GroupRow(
        shape, rememberVectorPainter(Icons.Rounded.LocationOn), stringResource(R.string.parked_switch), stringResource(R.string.parked_switch_body),
        trailing = { CheckSwitch(wanted) },
    ) {
        wanted = !wanted
        ParkedStore.setWanted(context, wanted)
        if (!wanted) {
            ParkedStore.forget(context)
            ParkedNotice.hide(context)
        }
    }
}
