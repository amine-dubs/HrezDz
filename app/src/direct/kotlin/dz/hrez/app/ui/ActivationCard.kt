package dz.hrez.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dz.hrez.app.R
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.RedeemResult

/** Install ID and code box. Website APK only: Play requires its own billing for anything that unlocks features. */
@Composable
fun ActivationCard() {
    val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    val id = remember { Prefs.installId(ctx) }
    val shown = id.take(5) + "-" + id.drop(5)
    HrezCard {
        Text(stringResource(R.string.activation_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.activation_install_id))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            OneLineText(shown, MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), Modifier.weight(1f))
            OutlinedButton(onClick = { ctx.copyText(shown) }) { Text(stringResource(R.string.copy)) }
        }
        OutlinedTextField(code, { code = it }, label = { Text(stringResource(R.string.activation_hint)) }, modifier = Modifier.fillMaxWidth(), maxLines = 3)
        Button(
            onClick = {
                val r = Entitlement.redeem(ctx, code)
                val msg = when (r) {
                    RedeemResult.OK -> { code = ""; R.string.act_ok }
                    RedeemResult.INVALID -> R.string.act_invalid
                    RedeemResult.OTHER_DEVICE -> R.string.act_other_device
                    RedeemResult.USED -> R.string.act_used
                    RedeemResult.CLOCK -> R.string.act_clock
                    RedeemResult.ERROR -> R.string.ent_unreadable
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            },
            enabled = code.isNotBlank(), modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.activation_apply)) }
    }
}
