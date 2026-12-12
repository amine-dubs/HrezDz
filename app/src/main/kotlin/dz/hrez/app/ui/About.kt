package dz.hrez.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dz.hrez.app.BuildConfig
import dz.hrez.app.R

/** Public ways to reach the author. */
object Contact {
    const val EMAIL = "hrezappofficial@gmail.com"
    const val SOURCE = "https://github.com/amine-dubs/HrezDz"
    const val INSTAGRAM = "https://instagram.com/aminedubs"
    const val TELEGRAM = "https://t.me/aminedubs"
}

fun android.content.Context.writeMail(subject: String, body: String = "") =
    openSafely(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${Contact.EMAIL}?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}")))

/** Feedback and source code. In both builds, so it must never mention payment or codes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutCard() {
    val ctx = LocalContext.current
    HrezCard {
        Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.about_body))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { ctx.writeMail("Hrez feedback (${BuildConfig.VERSION_NAME})") }) { Text(stringResource(R.string.about_email)) }
            OutlinedButton(onClick = { ctx.openUrl(Contact.SOURCE) }) { Text("GitHub") }
            OutlinedButton(onClick = { ctx.openUrl(Contact.INSTAGRAM) }) { Text("Instagram") }
            OutlinedButton(onClick = { ctx.openUrl(Contact.TELEGRAM) }) { Text("Telegram") }
        }
    }
}
