package dz.hrez.app.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.sp
import dz.hrez.app.R
import dz.hrez.app.data.Country
import dz.hrez.app.data.Imei
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.VaultRead
import dz.hrez.app.data.VaultStore

private val STEPS = listOf(
    R.string.step_0_title to R.string.step_0_body, R.string.step_1_title to R.string.step_1_body,
    R.string.step_2_title to R.string.step_2_body, R.string.step_3_title to R.string.step_3_body,
    R.string.step_4_title to R.string.step_4_body, R.string.step_5_title to R.string.step_5_body,
    R.string.step_6_title to R.string.step_6_body,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StolenTab() {
    val ctx = LocalContext.current
    var done by remember { mutableStateOf(Prefs.ticks(ctx, "stolenDone")) }
    val vaultRead = remember { VaultStore(ctx).read() }
    val phones = (vaultRead as? VaultRead.Ok)?.phones.orEmpty()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TitleWithHelp(stringResource(R.string.stolen_title), HelpTopic.STOLEN)
        Muted(stringResource(R.string.stolen_sub))
        Progress(done.size, STEPS.size)
        PoliceNumbers()
        STEPS.forEachIndexed { i, (h, b) ->
            HrezCard {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StepBadge(i + 1, i in done)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(h), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Muted(stringResource(b))
                        if (i == 0) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { ctx.openUrl("https://www.google.com/android/find") }) { Text(stringResource(R.string.open_find)) }
                            OutlinedButton(onClick = { ctx.openUrl("https://smartthingsfind.samsung.com") }) { Text(stringResource(R.string.open_samsung)) }
                        }
                    }
                    Checkbox(checked = i in done, onCheckedChange = { Prefs.setTick(ctx, "stolenDone", i, it); done = Prefs.ticks(ctx, "stolenDone") })
                }
            }
        }
        HrezCard {
            Text(stringResource(R.string.your_imeis), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val all = phones.flatMap { p -> listOf(p.imei1, p.imei2).filter { it.isNotEmpty() }.map { p.name to it } }
            if (vaultRead is VaultRead.Unreadable) Text(stringResource(R.string.vault_unreadable), color = MaterialTheme.colorScheme.error)
            else if (all.isEmpty()) Muted(stringResource(R.string.no_imeis))
            all.forEach { (n, imei) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Muted(n); Text(Imei.format(imei), fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                    OutlinedButton(onClick = { ctx.copyText(imei) }) { Text(stringResource(R.string.copy)) }
                }
            }
        }
    }
}

/** Big buttons with the police numbers of the country the phone is in, which the owner can change. */
@Composable
private fun PoliceNumbers() {
    val ctx = LocalContext.current
    var country by remember { mutableStateOf(Country.of(ctx)) }
    var choosing by remember { mutableStateOf(false) }
    val locale = ctx.resources.configuration.locales[0]
    val numbers = Country.police[country]
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (numbers != null) stringResource(R.string.police_in, Country.name(country, locale)) else stringResource(R.string.police_unknown),
            Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.change_country)) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        (numbers ?: listOf("112" to Country.Force.POLICE)).forEach { (num, force) ->
            Button(
                onClick = { ctx.dial(num) }, Modifier.weight(1f).padding(vertical = 2.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = Color.White),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(num, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Filled.Phone, null, modifier = Modifier.size(12.dp))
                        Text(
                            stringResource(
                                when (force) {
                                    Country.Force.POLICE -> R.string.police
                                    Country.Force.GENDARMERIE -> R.string.gendarmerie
                                    Country.Force.NATIONAL_GUARD -> R.string.national_guard
                                },
                            ),
                            fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
    if (choosing) CountryDialog(
        selected = Prefs.country(ctx), locale = locale, onDismiss = { choosing = false },
        onPick = { Prefs.setCountry(ctx, it); country = Country.of(ctx); choosing = false },
    )
}

/** All countries in alphabetical order with a search box. An empty code means "follow the mobile network". */
@Composable
internal fun CountryDialog(selected: String, locale: java.util.Locale, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val ctx = LocalContext.current
    var search by remember { mutableStateOf("") }
    val countries = remember(locale) { Country.sorted(locale) }
    val shown = countries.filter { Country.plain(search) in Country.plain(it.second) }
    val here = Country.detect(ctx)
    val auto = stringResource(R.string.country_auto) + if (here.isEmpty()) "" else " (${Country.name(here, locale)})"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_country)) },
        text = {
            Column {
                androidx.compose.material3.OutlinedTextField(
                    search, { search = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.country_search)) },
                )
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    val rows = if (search.isBlank()) listOf("" to auto) + shown else shown
                    items(rows.size, key = { rows[it].first }) { i ->
                        val (code, name) = rows[i]
                        TextButton(onClick = { onPick(code) }, Modifier.fillMaxWidth()) {
                            Text(name, Modifier.weight(1f), fontWeight = if (code == selected) FontWeight.Bold else FontWeight.Normal)
                            Country.police[code]?.let { Text(it.first().first, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
                if (shown.isEmpty()) Text(stringResource(R.string.country_none), Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private enum class Go { SETTINGS, SECURITY, FIND, SAMSUNG, VAULT, BATTERY }

private val CHECKS = listOf(
    Triple(R.string.check_0_title, R.string.check_0_body, Go.SETTINGS),
    Triple(R.string.check_1_title, R.string.check_1_body, Go.FIND),
    Triple(R.string.check_2_title, R.string.check_2_body, Go.SAMSUNG),
    Triple(R.string.check_3_title, R.string.check_3_body, Go.SECURITY),
    Triple(R.string.check_4_title, R.string.check_4_body, Go.SECURITY),
    Triple(R.string.check_5_title, R.string.check_5_body, Go.VAULT),
    Triple(R.string.check_6_title, R.string.check_6_body, Go.VAULT),
    Triple(R.string.check_7_title, R.string.check_7_body, Go.BATTERY),
    Triple(R.string.check_8_title, R.string.check_8_body, Go.VAULT),
)

@Composable
fun ChecklistTab(onGoVault: () -> Unit) {
    val ctx = LocalContext.current
    var done by remember { mutableStateOf(Prefs.ticks(ctx, "checkDone")) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(stringResource(R.string.check_title))
        Muted(stringResource(R.string.check_sub))
        Progress(done.size, CHECKS.size)
        CHECKS.forEachIndexed { i, (h, b, go) ->
            HrezCard {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StepBadge(i + 1, i in done)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(h), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Muted(stringResource(b))
                        OutlinedButton(
                            onClick = {
                                when (go) {
                                    Go.SETTINGS -> ctx.openSafely(Intent(Settings.ACTION_SETTINGS))
                                    Go.SECURITY -> ctx.openSafely(Intent(Settings.ACTION_SECURITY_SETTINGS))
                                    Go.FIND -> ctx.openUrl("https://www.google.com/android/find")
                                    Go.SAMSUNG -> ctx.openUrl("https://smartthingsfind.samsung.com")
                                    Go.VAULT -> onGoVault()
                                    Go.BATTERY -> ctx.openAppBatterySettings()
                                }
                            },
                        ) { Text(stringResource(if (go == Go.VAULT) R.string.tab_vault else R.string.open_settings)) }
                    }
                    Checkbox(checked = i in done, onCheckedChange = { Prefs.setTick(ctx, "checkDone", i, it); done = Prefs.ticks(ctx, "checkDone") })
                }
            }
        }
    }
}
