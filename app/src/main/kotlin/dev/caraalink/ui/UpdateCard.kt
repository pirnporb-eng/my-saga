package dev.caraalink.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.caraalink.R
import dev.caraalink.update.NewVersion
import dev.caraalink.update.UpdateStep
import dev.caraalink.update.Updater
import dev.caraalink.update.sizeText

/** Shown when there is a new version. [onLater] is null when it can't be put off. */
@Composable
fun UpdateCard(updater: Updater, version: NewVersion, onLater: (() -> Unit)?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.update_ready, version.name), style = MaterialTheme.typography.titleLarge)
            when (updater.step) {
                UpdateStep.WAITING -> {
                    for (change in version.whatsNew) Text("• $change")
                    if (updater.needsPermission()) Text(stringResource(R.string.update_first_time))
                    updater.message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = updater::update) { Text(stringResource(R.string.update_button, sizeText(version.size))) }
                        if (onLater != null) TextButton(onClick = onLater) { Text(stringResource(R.string.update_later)) }
                    }
                }
                UpdateStep.DOWNLOADING -> {
                    Text(stringResource(R.string.update_downloading, (updater.progress * 100).toInt()))
                    LinearProgressIndicator(progress = { updater.progress }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = updater::cancel) { Text(stringResource(R.string.cancel)) }
                }
                UpdateStep.INSTALLING -> {
                    Text(stringResource(R.string.update_installing))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    TextButton(onClick = updater::cancel) { Text(stringResource(R.string.cancel)) }
                }
            }
        }
    }
}

/** The whole screen, until the new version is in. When it doesn't work, for example without internet, the app can still be used. */
@Composable
fun UpdateScreen(updater: Updater, version: NewVersion) {
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.update_needed), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(8.dp))
            Text(stringResource(R.string.update_needed_why), modifier = Modifier.padding(horizontal = 8.dp))
            UpdateCard(updater, version, onLater = if (updater.message != null) updater::hide else null)
        }
    }
}

/** In Settings: the installed version, and a row that looks for a newer one. */
@Composable
fun UpdateGroup(updater: Updater) {
    val version = updater.newVersion
    if (version != null) {
        UpdateCard(updater, version, onLater = null)
        return
    }
    val status = when {
        updater.isChecking -> stringResource(R.string.update_checking)
        else -> updater.message?.let { stringResource(it) } ?: stringResource(R.string.update_installed, updater.installedVersion)
    }
    Group({ shape ->
        GroupRow(shape, rememberVectorPainter(Icons.Rounded.Refresh), stringResource(R.string.settings_updates), status, onClick = updater::checkNow)
    })
}
