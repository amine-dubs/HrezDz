package dz.hrez.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dz.hrez.app.R
import dz.hrez.app.data.Updates
import dz.hrez.app.data.ltr

/** "A new version is available", with a button to the website. Shown only when there is one. */
@Composable
fun UpdateCard(canPostpone: Boolean) {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    LaunchedEffect(tick) { Updates.check(ctx) }
    val version = Updates.available ?: return
    if (canPostpone && Updates.postponed) return
    HrezCard {
        Text(stringResource(R.string.update_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.update_body, ltr(version)))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { ctx.openUrl(Updates.SITE) }) { Text(stringResource(R.string.update_get)) }
            if (canPostpone) TextButton(onClick = { Updates.postpone(ctx) }) { Text(stringResource(R.string.update_later)) }
        }
    }
}
