package dz.hrez.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import dz.hrez.app.R
import dz.hrez.app.data.Locales
import dz.hrez.app.data.Prefs

/** Shows the current language; a tap opens the list. Used on the first start and in the More tab. */
@Composable
fun LanguageButton(onLanguageChanged: () -> Unit) {
    val ctx = LocalContext.current
    val current = Prefs.lang(ctx)
    var choosing by remember { mutableStateOf(false) }
    val options = listOf<Pair<String?, String>>(null to stringResource(R.string.lang_system)) + Locales.all
    OutlinedButton(onClick = { choosing = true }, Modifier.fillMaxWidth()) {
        Text(options.firstOrNull { it.first == current }?.second ?: options[0].second)
    }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(stringResource(R.string.language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (code, label) ->
                    val pick = { choosing = false; if (code != current) { Prefs.setLang(ctx, code); onLanguageChanged() } }
                    Row(Modifier.fillMaxWidth().clickable(onClick = pick), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = code == current, onClick = pick)
                        Text(label)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }) { Text(stringResource(R.string.cancel)) } },
    )
}
