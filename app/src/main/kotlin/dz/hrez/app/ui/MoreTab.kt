package dz.hrez.app.ui

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dz.hrez.app.BuildConfig
import dz.hrez.app.R
import dz.hrez.app.catcher.AdminReceiver
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.Wipe
import dz.hrez.app.ads.findActivity

@Composable
fun MoreTab(onLanguageChanged: () -> Unit) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val current = Prefs.lang(ctx)
    val options = listOf<Pair<String?, String>>(null to stringResource(R.string.lang_system), "en" to "English", "fr" to "Français", "ar" to "العربية")
    val eraseAll = rememberLockGate {
        runCatching {
            (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager)
                .removeActiveAdmin(ComponentName(ctx, AdminReceiver::class.java))
        }
        Wipe.all(ctx)
        Toast.makeText(ctx, R.string.wiped, Toast.LENGTH_SHORT).show()
        onLanguageChanged()
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(stringResource(R.string.more_title))
        HrezCard {
            Text(stringResource(R.string.language), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            options.forEach { (code, label) ->
                Row(
                    Modifier.fillMaxWidth().clickable { if (code != current) { Prefs.setLang(ctx, code); onLanguageChanged() } },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = code == current, onClick = { if (code != current) { Prefs.setLang(ctx, code); onLanguageChanged() } })
                    Text(label)
                }
            }
        }
        ContactSection()
        AboutCard()
        if (dz.hrez.app.ads.Ads.privacyOptionsNeeded) {
            androidx.compose.material3.OutlinedButton(
                onClick = { ctx.findActivity()?.let { dz.hrez.app.ads.Ads.showPrivacyOptions(it) } }, Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.privacy_options)) }
        }
        val openHelp = LocalOpenHelp.current
        HrezCard {
            Text(stringResource(R.string.help_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            androidx.compose.material3.OutlinedButton(onClick = { openHelp(null) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.help_open)) }
            androidx.compose.material3.OutlinedButton(onClick = { openHelp(HelpTopic.PRIVACY) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.privacy_title)) }
        }
        HrezCard {
            Muted(stringResource(R.string.wipe_note))
            Button(
                onClick = { confirm = true }, Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
            ) { Text(stringResource(R.string.wipe)) }
        }
        Muted(stringResource(R.string.version) + " " + BuildConfig.VERSION_NAME)
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            text = { Text(stringResource(R.string.wipe_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; eraseAll() }) { Text(stringResource(R.string.del), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
