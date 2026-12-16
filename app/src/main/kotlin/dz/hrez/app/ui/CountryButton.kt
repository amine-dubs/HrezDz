package dz.hrez.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import dz.hrez.app.R
import dz.hrez.app.data.Country
import dz.hrez.app.data.Prefs

/** Shows the chosen country, or the one the phone found; a tap opens the list. Used on the first start. */
@Composable
fun CountryButton() {
    val ctx = LocalContext.current
    val locale = ctx.resources.configuration.locales[0]
    var chosen by remember { mutableStateOf(Prefs.country(ctx)) }
    var choosing by remember { mutableStateOf(false) }
    val here = Country.detect(ctx)
    val label = when {
        chosen.isNotEmpty() -> Country.name(chosen, locale)
        here.isNotEmpty() -> stringResource(R.string.country_auto) + " (${Country.name(here, locale)})"
        else -> stringResource(R.string.country_auto)
    }
    OutlinedButton(onClick = { choosing = true }, Modifier.fillMaxWidth()) { Text(label, textAlign = TextAlign.Center) }
    if (choosing) CountryDialog(
        selected = chosen, locale = locale, onDismiss = { choosing = false },
        onPick = { Prefs.setCountry(ctx, it); chosen = it; choosing = false },
    )
}
