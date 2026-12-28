package dev.caraalink.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.mysaga.looks.Theme
import dev.caraalink.R
import dev.caraalink.settings.AppSettings

/** The themes of the car's home screen. A connected car changes at once. */
@Composable
fun CarThemePicker() {
    val context = LocalContext.current
    var chosen by remember { mutableStateOf(AppSettings.carTheme(context)) }
    SectionHeader(stringResource(R.string.themes_title), stringResource(R.string.themes_body))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (three in Theme.entries.chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (theme in three) {
                    ThemePicture(theme, theme == chosen, Modifier.weight(1f)) {
                        chosen = theme
                        AppSettings.setCarTheme(context, theme)
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemePicture(theme: Theme, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier.clip(shape).clickable(role = Role.RadioButton, onClick = onClick).semantics { selected = chosen },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            painterResource(theme.wallpaper),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth().aspectRatio(1.6f)
                .border(3.dp, if (chosen) MaterialTheme.colorScheme.primary else Color.Transparent, shape)
                .padding(5.dp).clip(RoundedCornerShape(12.dp)),
        )
        Text(theme.title, Modifier.padding(4.dp), style = MaterialTheme.typography.labelLarge)
    }
}
