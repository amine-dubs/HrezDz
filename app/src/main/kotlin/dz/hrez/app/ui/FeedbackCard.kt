package dz.hrez.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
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

/** Feedback and source link, in both builds. No payment wording here: the Play build must carry none. */
@Composable
fun FeedbackCard() {
    val ctx = LocalContext.current
    if (BuildConfig.CONTACT_EMAIL.isBlank() && BuildConfig.SOURCE_URL.isBlank()) return
    HrezCard {
        Text(stringResource(R.string.feedback_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.feedback_body))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (BuildConfig.CONTACT_EMAIL.isNotBlank()) {
                val subject = Uri.encode("Hrez " + BuildConfig.VERSION_NAME + " feedback")
                OutlinedButton(onClick = {
                    ctx.openSafely(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:${BuildConfig.CONTACT_EMAIL}?subject=$subject")))
                }) { Text(stringResource(R.string.feedback_email)) }
            }
            if (BuildConfig.SOURCE_URL.isNotBlank())
                OutlinedButton(onClick = { ctx.openUrl(BuildConfig.SOURCE_URL) }) { Text(stringResource(R.string.feedback_source)) }
        }
    }
}
