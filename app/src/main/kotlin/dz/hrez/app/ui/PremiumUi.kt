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
import dz.hrez.app.ads.Ads
import dz.hrez.app.ads.findActivity
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.RedeemResult
import dz.hrez.app.data.Rules
import java.text.DateFormat
import java.util.Date

private fun date(ms: Long) = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

/** Shows what is unlocked and offers the 3-ad week. */
@Composable
fun PremiumCard() {
    val ctx = LocalContext.current
    val s = Entitlement.state
    val now = System.currentTimeMillis()
    val tampered = Rules.clockTampered(s, now)
    val premium = Rules.isPremium(s, now)
    HrezCard {
        Text(stringResource(R.string.prem_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        when {
            tampered -> Muted(stringResource(R.string.act_clock))
            Rules.isAdFree(s, now) -> Text(stringResource(R.string.prem_adfree_until, date(s.adFreeUntil)), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            premium -> Text(stringResource(R.string.prem_on_until, date(s.premiumUntil)), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            else -> {
                Muted(stringResource(R.string.prem_ads_note, Rules.ADS_NEEDED))
                val next = s.adProgress + 1
                Button(
                    onClick = {
                        val act = ctx.findActivity() ?: return@Button
                        if (!Ads.rewardedLoaded) { Ads.loadRewarded(act); return@Button }
                        Ads.showRewarded(act) {
                            Entitlement.onAdWatched(ctx)
                            if (Entitlement.isPremium(ctx)) Toast.makeText(ctx, R.string.prem_unlocked, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = Ads.rewardedLoaded || Ads.loadFailed, modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        when {
                            Ads.rewardedLoaded -> stringResource(R.string.prem_watch, next, Rules.ADS_NEEDED)
                            Ads.loadFailed -> stringResource(R.string.prem_retry)
                            else -> stringResource(R.string.prem_loading)
                        },
                    )
                }
            }
        }
    }
}

/** Install ID + code box. In the `play` flavour this says nothing about payment. */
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
            Text(shown, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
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
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            },
            enabled = code.isNotBlank(), modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.activation_apply)) }
    }
}
