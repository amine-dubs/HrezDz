package dz.hrez.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dz.hrez.app.R
import dz.hrez.app.catcher.FoundNotice
import dz.hrez.app.catcher.SimCheck
import dz.hrez.app.data.AlertStore
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.SafExport
import dz.hrez.app.data.Telegram
import dz.hrez.app.data.TelegramConfig
import dz.hrez.app.data.TelegramStore
import dz.hrez.app.data.TelegramValidator
import dz.hrez.app.data.VaultBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Collapsible Alerts section (Email + optional Telegram bot), with a live summary badge. */
@Composable
fun AlertsSection(tick: Int, rev: Int, emailContent: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    val hasMail = remember(tick, rev, open) { AlertStore.load(ctx) != null }
    val hasTg = remember(tick, rev, open) { TelegramStore.load(ctx) != null }
    val mailLabel = stringResource(R.string.about_email)
    val summary = when {
        hasMail && hasTg -> "$mailLabel + Telegram"
        hasMail -> mailLabel
        hasTg -> "Telegram"
        else -> stringResource(R.string.alerts_off)
    }
    HrezCard {
        val alertsState = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = alertsState },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.alerts_section_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                summary,
                color = if (hasMail || hasTg) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            Text(if (open) "▲" else "▼", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.primary)
        }
    }
    if (open) {
        emailContent()
        TelegramCard(tick, rev)
    }
}

/** Optional Telegram bot alert card. */
@Composable
private fun TelegramCard(tick: Int, rev: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun toast(id: Int) = Toast.makeText(ctx, id, Toast.LENGTH_LONG).show()

    var tgSaved by remember(tick, rev) { mutableStateOf(TelegramStore.load(ctx)) }
    var tgEditing by remember { mutableStateOf(false) }
    var tgToken by remember { mutableStateOf("") }
    var tgChat by remember { mutableStateOf("") }
    var tgBusy by remember { mutableStateOf(false) }
    val openTgEdit = rememberLockGate {
        tgToken = ""
        tgChat = tgSaved?.chatId.orEmpty()
        tgEditing = true
    }
    val removeTg = rememberLockGate {
        TelegramStore.clear(ctx)
        tgSaved = null
        tgEditing = false
        toast(R.string.tg_removed)
    }

    HrezCard {
        Text(stringResource(R.string.tg_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.tg_body))
        val cfg = tgSaved
        if (cfg != null && !tgEditing) {
            Text(stringResource(R.string.tg_connected, cfg.chatId), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        tgBusy = true
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching { Telegram.sendMessage(cfg, ctx.getString(R.string.tg_test_msg)) }.isSuccess
                            }
                            tgBusy = false
                            toast(if (ok) R.string.tg_test_ok else R.string.tg_test_fail)
                        }
                    },
                    enabled = !tgBusy,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.tg_test)) }
                OutlinedButton(onClick = openTgEdit, enabled = !tgBusy, modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.em_change))
                }
            }
            TextButton(onClick = removeTg, enabled = !tgBusy) { Text(stringResource(R.string.tg_remove)) }
        } else {
            OutlinedTextField(
                tgToken, { tgToken = it.take(100) },
                label = { Text(stringResource(R.string.tg_token)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                tgChat, { tgChat = it.take(30) },
                label = { Text(stringResource(R.string.tg_chat)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (!TelegramValidator.valid(tgToken, tgChat)) { toast(R.string.tg_invalid); return@Button }
                        val next = TelegramConfig(tgToken.trim(), tgChat.trim())
                        TelegramStore.save(ctx, next)
                        tgSaved = next
                        tgToken = ""
                        tgEditing = false
                        toast(R.string.tg_saved)
                    },
                    enabled = tgToken.isNotBlank() && tgChat.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.save)) }
                if (tgEditing) OutlinedButton(onClick = { tgEditing = false; tgToken = "" }, Modifier.weight(1f)) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }
}

/** Collapsible Extra protection section (discreet mode, reboot & SIM alerts, SAF synced folder, "If found" note). */
@Composable
fun ProtectionExtrasCard(tick: Int) {
    val ctx = LocalContext.current
    fun toast(id: Int) = Toast.makeText(ctx, id, Toast.LENGTH_LONG).show()

    var open by rememberSaveable { mutableStateOf(false) }
    var discreet by remember(tick) { mutableStateOf(Prefs.discreetMode(ctx)) }
    var safUri by remember(tick) { mutableStateOf(Prefs.safFolderUri(ctx)) }
    var restartOn by remember(tick) { mutableStateOf(Prefs.restartAlertEnabled(ctx)) }
    var simOn by remember(tick) { mutableStateOf(Prefs.simAlertEnabled(ctx)) }
    var foundText by remember(tick) { mutableStateOf(Prefs.foundMessage(ctx)) }

    val safReady = SafExport.hasAccess(ctx, safUri)
    val activeCount = listOf(discreet, restartOn, simOn, safReady, foundText.isNotBlank()).count { it }

    val stopDiscreet = rememberLockGate { Prefs.setDiscreetMode(ctx, false); discreet = false }
    val stopRestart = rememberLockGate { Prefs.setRestartAlertEnabled(ctx, false); restartOn = false }
    val stopSim = rememberLockGate {
        Prefs.setSimAlertEnabled(ctx, false)
        Prefs.setSimHash(ctx, "")
        simOn = false
    }
    val reqPhoneState = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val h = SimCheck.currentHash(ctx).orEmpty()
            Prefs.setSimHash(ctx, h)
            Prefs.setSimAlertEnabled(ctx, true)
            simOn = true
        } else toast(R.string.sim_perm_needed)
    }
    val pickSaf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            Prefs.setSafFolderUri(ctx, uri.toString())
            safUri = uri.toString()
            toast(if (VaultBackup.isAway(uri.authority)) R.string.saf_on else R.string.saf_body_local)
        }
    }
    val clearSaf = rememberLockGate {
        if (safUri.isNotBlank()) runCatching {
            ctx.contentResolver.releasePersistableUriPermission(
                Uri.parse(safUri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        Prefs.setSafFolderUri(ctx, "")
        safUri = ""
    }
    val changeSaf = rememberLockGate {
        runCatching { pickSaf.launch(null) }.onFailure { toast(R.string.dialer_fail) }
    }
    val saveFound = {
        Prefs.setFoundMessage(ctx, foundText)
        FoundNotice.sync(ctx)
        toast(if (foundText.isBlank()) R.string.found_cleared else R.string.found_saved)
    }
    val gatedSaveFound = rememberLockGate { saveFound() }
    val clearFound = rememberLockGate {
        foundText = ""
        Prefs.setFoundMessage(ctx, "")
        FoundNotice.clear(ctx)
        toast(R.string.found_cleared)
    }

    HrezCard {
        val extrasState = stringResource(if (open) R.string.state_expanded else R.string.state_collapsed)
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { open = !open }
                .semantics { stateDescription = extrasState },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.extras_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                if (activeCount > 0) stringResource(R.string.extras_count, activeCount) else stringResource(R.string.alerts_off),
                color = if (activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            Text(if (open) "▲" else "▼", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.primary)
        }
    }

    if (open) {
        HrezCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.discreet_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Muted(stringResource(R.string.discreet_body))
                }
                Switch(checked = discreet, onCheckedChange = { on -> if (on) { Prefs.setDiscreetMode(ctx, true); discreet = true } else stopDiscreet() })
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.restart_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Muted(stringResource(R.string.restart_body))
                }
                Switch(checked = restartOn, onCheckedChange = { on -> if (on) { Prefs.setRestartAlertEnabled(ctx, true); restartOn = true } else stopRestart() })
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.sim_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Muted(stringResource(R.string.sim_body))
                }
                Switch(checked = simOn, onCheckedChange = { on ->
                    if (!on) { stopSim(); return@Switch }
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                        Prefs.setSimHash(ctx, SimCheck.currentHash(ctx).orEmpty())
                        Prefs.setSimAlertEnabled(ctx, true)
                        simOn = true
                    } else reqPhoneState.launch(Manifest.permission.READ_PHONE_STATE)
                })
            }

            Text(stringResource(R.string.saf_title), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val safAway = safReady && VaultBackup.isAway(Uri.parse(safUri).authority)
            when {
                safReady && !safAway -> Muted(stringResource(R.string.saf_body_local))
                safReady -> Muted(stringResource(R.string.saf_body_on))
                else -> Muted(stringResource(R.string.saf_body_off))
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        if (safReady) changeSaf()
                        else runCatching { pickSaf.launch(null) }.onFailure { toast(R.string.dialer_fail) }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(if (safReady) R.string.saf_change else R.string.saf_pick)) }
                if (safUri.isNotBlank()) OutlinedButton(onClick = clearSaf, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.saf_off))
                }
            }
        }

        HrezCard {
            Text(stringResource(R.string.found_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Muted(stringResource(R.string.found_body))
            OutlinedTextField(
                foundText, { foundText = it.take(160) },
                label = { Text(stringResource(R.string.found_hint)) },
                modifier = Modifier.fillMaxWidth(),
                maxLines = 3,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val existing = Prefs.foundMessage(ctx)
                        if (existing.isNotBlank() && foundText.trim() != existing) gatedSaveFound() else saveFound()
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.save)) }
                if (foundText.isNotBlank()) OutlinedButton(
                    onClick = {
                        if (Prefs.foundMessage(ctx).isNotBlank()) clearFound()
                        else { foundText = ""; toast(R.string.found_cleared) }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.found_clear)) }
            }
            Muted(stringResource(R.string.found_lock_tip))
            OutlinedButton(
                onClick = {
                    val ok = runCatching {
                        ctx.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.isSuccess
                    if (!ok) ctx.openSafely(Intent(Settings.ACTION_SETTINGS))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.found_open_lock_settings)) }
        }
    }
}
