package dz.hrez.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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
@Composable
fun ContactSection() {
    val ctx = LocalContext.current
    val id = remember { Prefs.installId(ctx).let { it.take(5) + "-" + it.drop(5) } }
    val msg = stringResource(R.string.contact_message, id)
    HrezCard {
        Text(stringResource(R.string.contact_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.contact_body))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (BuildConfig.CONTACT_WHATSAPP.isNotBlank())
                OutlinedButton(onClick = { ctx.openUrl("https://wa.me/${BuildConfig.CONTACT_WHATSAPP}?text=${Uri.encode(msg)}") }) { Text(stringResource(R.string.contact_whatsapp)) }
            if (BuildConfig.CONTACT_TELEGRAM.isNotBlank())
                OutlinedButton(onClick = { ctx.openUrl("https://t.me/${BuildConfig.CONTACT_TELEGRAM}") }) { Text(stringResource(R.string.contact_telegram)) }
            if (BuildConfig.CONTACT_EMAIL.isNotBlank())
                OutlinedButton(onClick = { ctx.openSafely(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${BuildConfig.CONTACT_EMAIL}?subject=Hrez&body=${Uri.encode(msg)}"))) }) { Text(stringResource(R.string.contact_email)) }
        }
    }
}
