package dz.hrez.app.ui

import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.fillMaxWidth
import dz.hrez.app.R
import dz.hrez.app.ads.findActivity
import dz.hrez.app.data.Billing
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Rules

private const val MANAGE_URL = "https://play.google.com/store/account/subscriptions?sku=${Billing.SUB_ID}&package=app.hrez"

/** Google Play subscription card (play flavor only). */
@Composable
fun SubscriptionCard(showUnreadable: Boolean = false) {
    val ctx = LocalContext.current
    if (Entitlement.unreadable) {
        if (showUnreadable) {
            HrezCard {
                Text(stringResource(R.string.ent_unreadable), color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { Entitlement.retryLoad(ctx) }, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.retry))
                }
            }
        }
        return
    }
    val subActive = Rules.isSubActive(Entitlement.state, System.currentTimeMillis())
    if (subActive) {
        HrezCard {
            Text(stringResource(R.string.sub_active_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Muted(stringResource(R.string.sub_active_body))
            OutlinedButton(onClick = { ctx.openUrl(MANAGE_URL) }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sub_manage))
            }
        }
        return
    }
    if (Billing.pending) {
        HrezCard { Muted(stringResource(R.string.sub_pending)) }
    }
    if (!Billing.available) return
    val yearly = Billing.yearly
    val monthly = Billing.monthly
    HrezCard {
        Text(stringResource(R.string.sub_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.sub_perks))
        if (yearly != null) {
            Button(
                onClick = { ctx.findActivity()?.let { Billing.launch(it, yearly) } },
                enabled = !Billing.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    if (yearly.hasTrial) stringResource(R.string.sub_yearly_trial, yearly.price)
                    else stringResource(R.string.sub_yearly, yearly.price),
                )
            }
        }
        if (monthly != null) {
            OutlinedButton(
                onClick = { ctx.findActivity()?.let { Billing.launch(it, monthly) } },
                enabled = !Billing.busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.sub_monthly, monthly.price))
            }
        }
        Muted(stringResource(R.string.sub_terms))
    }
}
