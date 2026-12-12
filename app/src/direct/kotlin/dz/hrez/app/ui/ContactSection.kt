package dz.hrez.app.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dz.hrez.app.BuildConfig
import dz.hrez.app.R
import dz.hrez.app.data.Prefs

/** Website APK only. The Play build has an empty version of this file, so it carries no payment wording. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContactSection() {
    val ctx = LocalContext.current
    val id = remember { Prefs.installId(ctx).let { it.take(5) + "-" + it.drop(5) } }
    val msg = stringResource(R.string.contact_message, id)
    ActivationCard()
    HrezCard {
        Text(stringResource(R.string.contact_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.contact_body))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (BuildConfig.CONTACT_WHATSAPP.isNotBlank())
                OutlinedButton(onClick = { ctx.openUrl("https://wa.me/${BuildConfig.CONTACT_WHATSAPP}?text=${Uri.encode(msg)}") }) { Text(stringResource(R.string.contact_whatsapp)) }
            // Telegram and Instagram cannot prefill a message, so the request (with the install ID) is copied first.
            OutlinedButton(onClick = { ctx.copyText(msg); ctx.openUrl(Contact.TELEGRAM) }) { Text(stringResource(R.string.contact_telegram)) }
            OutlinedButton(onClick = { ctx.copyText(msg); ctx.openUrl(Contact.INSTAGRAM) }) { Text("Instagram") }
            OutlinedButton(onClick = { ctx.writeMail("Hrez", msg) }) { Text(stringResource(R.string.contact_email)) }
        }
    }
}
