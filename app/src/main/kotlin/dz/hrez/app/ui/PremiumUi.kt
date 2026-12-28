package dz.hrez.app.ui

import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import dz.hrez.app.R
import dz.hrez.app.ads.Ads
import dz.hrez.app.ads.findActivity
import dz.hrez.app.data.Entitlement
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
    val subActive = Rules.isSubActive(s, now)
    val premium = Rules.isPremium(s, now)
    SubscriptionCard()
    if (subActive) return
    HrezCard {
        Text(stringResource(R.string.prem_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        when {
            Entitlement.unreadable -> {
                Text(stringResource(R.string.ent_unreadable), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { Entitlement.retryLoad(ctx) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.retry)) }
            }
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
