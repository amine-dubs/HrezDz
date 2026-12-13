package dz.hrez.app.ui

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dz.hrez.app.R
import dz.hrez.app.catcher.AdminReceiver
import dz.hrez.app.catcher.AlarmSounds
import dz.hrez.app.catcher.CaptureService
import dz.hrez.app.data.AlertStore
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Relay
import dz.hrez.app.data.RelayException
import dz.hrez.app.data.VerifiedEmail
import dz.hrez.app.data.Prefs as P2
import kotlinx.coroutines.launch
import dz.hrez.app.data.Images
import dz.hrez.app.data.Intruder
import dz.hrez.app.data.IntruderStore
import dz.hrez.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun CatchTab() {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var rev by remember { mutableIntStateOf(0) }
    val dpm = remember { ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager }
    val admin = remember { ComponentName(ctx, AdminReceiver::class.java) }

    // Everything below re-reads on resume (after the user comes back from a Settings screen).
    val premium = remember(tick, rev, Entitlement.state) { Entitlement.isPremium(ctx) }
    val adminOn = remember(tick, rev) { dpm.isAdminActive(admin) }
    val cameraOn = remember(tick, rev) { ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED }
    val locationOn = remember(tick, rev) { ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED }
    val notifOn = remember(tick, rev) {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val overlayOn = remember(tick, rev) { Settings.canDrawOverlays(ctx) }
    val exactOn = remember(tick, rev) { ctx.canScheduleExactAlarms() }
    val batteryOn = remember(tick, rev) { ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    var enabled by remember(tick) { mutableStateOf(Prefs.captureEnabled(ctx)) }
    var threshold by remember(tick) { mutableIntStateOf(Prefs.threshold(ctx)) }
    var showDisclosure by remember { mutableStateOf(false) }
    val photos = remember(tick, rev) { IntruderStore(ctx).list() }
    var viewing by remember { mutableStateOf<Intruder?>(null) }

    var sound by remember { mutableStateOf(Prefs.alarmSound(ctx)) }
    var showSounds by remember { mutableStateOf(false) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            if (AlarmSounds.importCustom(ctx, uri)) {
                Prefs.setAlarmSound(ctx, AlarmSounds.CUSTOM); sound = AlarmSounds.CUSTOM
                android.widget.Toast.makeText(ctx, R.string.snd_custom_ok, android.widget.Toast.LENGTH_SHORT).show()
            } else android.widget.Toast.makeText(ctx, R.string.snd_custom_bad, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val reqCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { rev++ }
    val reqLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { rev++ }
    val reqNotif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { rev++ }
    val reqAdmin = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { rev++ }

    // Weakening the protection needs the phone's screen lock. Turning things on does not.
    val stopCapture = rememberLockGate { Prefs.setCaptureEnabled(ctx, false); enabled = false }
    val removeAdmin = rememberLockGate { dpm.removeActiveAdmin(admin); Prefs.setCaptureEnabled(ctx, false); rev++ }
    // Saved, so the right photo is still deleted if the screen is recreated behind the lock.
    var photoToDelete by rememberSaveable { mutableLongStateOf(0L) }
    val deletePhoto = rememberLockGate {
        val store = IntruderStore(ctx)
        store.list().firstOrNull { it.ts == photoToDelete }?.let(store::delete)
        viewing = null; rev++
    }
    // The whole sound list is behind the lock: choosing a silent file would mute the alarm.
    val openSounds = rememberLockGate { showSounds = true }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Title(stringResource(R.string.catch_title))
        Muted(stringResource(R.string.catch_sub))
        PremiumCard()

        HrezCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.catch_enable), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Switch(
                    checked = enabled && adminOn && cameraOn && premium,
                    onCheckedChange = { on ->
                        if (!on) { stopCapture(); return@Switch }
                        if (!(adminOn && cameraOn && premium)) return@Switch  // premium and the setup list come first
                        Prefs.setCaptureEnabled(ctx, true); enabled = true
                    },
                )
            }
            Muted(stringResource(R.string.catch_threshold))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { n ->
                    FilterChip(selected = threshold == n, onClick = { Prefs.setThreshold(ctx, n); threshold = n }, label = { Text(stringResource(R.string.attempts_fmt, n)) })
                }
            }
        }

        HrezCard {
            var alarmOn by remember { mutableStateOf(Prefs.alarmEnabled(ctx)) }
            val stopAlarm = rememberLockGate { Prefs.setAlarmEnabled(ctx, false); alarmOn = false }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.alarm_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Switch(checked = alarmOn && adminOn && premium, onCheckedChange = { on ->
                    if (!on) { stopAlarm(); return@Switch }
                    if (!premium) {
                        android.widget.Toast.makeText(ctx, R.string.alarm_locked, android.widget.Toast.LENGTH_LONG).show()
                        return@Switch
                    }
                    if (!adminOn) {
                        android.widget.Toast.makeText(ctx, R.string.alarm_needs, android.widget.Toast.LENGTH_LONG).show()
                        return@Switch
                    }
                    Prefs.setAlarmEnabled(ctx, true); alarmOn = true
                })
            }
            Muted(stringResource(R.string.alarm_sub))
            Muted(stringResource(R.string.alarm_counts))
            if (!premium) Muted(stringResource(R.string.alarm_locked))
            else if (!adminOn) Muted(stringResource(R.string.alarm_needs))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Muted(stringResource(R.string.alarm_current))
                Text(stringResource(AlarmSounds.builtIn.firstOrNull { it.id == sound }?.label ?: R.string.snd_custom), fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(onClick = openSounds, Modifier.fillMaxWidth()) { Text(stringResource(R.string.alarm_pick)) }
            var details by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth().clickable { details = !details }, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.alarm_details), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(if (details) "▲" else "▼", color = MaterialTheme.colorScheme.primary)
            }
            if (details) {
                val lf = remember(tick, rev) { Prefs.lastFail(ctx) }
                Muted(
                    stringResource(R.string.alarm_seen) + ": " +
                        (if (lf == null) stringResource(R.string.alarm_seen_none)
                        else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM).format(Date(lf.second)) + " (#" + lf.first + ")"),
                )
                val ar = remember(tick, rev) { Prefs.alarmResult(ctx) }
                if (ar != null) {
                    val ok = ar.first == "ok"
                    Muted(
                        stringResource(R.string.alarm_last) + ": " +
                            (if (ok) stringResource(R.string.alarm_ok) else stringResource(R.string.alarm_fail) + " (" + ar.first.removePrefix("fail:") + ")"),
                    )
                    if (!ok) Muted(stringResource(R.string.alarm_hint))
                }
                val steps = remember(tick, rev) { Prefs.alarmLogLines(ctx) }
                if (steps.isNotEmpty()) {
                    Muted(stringResource(R.string.alarm_steps))
                    steps.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }
                }
            }
        }

        HrezCard {
            val ready = listOf(adminOn, cameraOn, locationOn, notifOn, overlayOn, exactOn)
            var setupOpen by remember { mutableStateOf(!ready.all { it }) }
            Row(Modifier.fillMaxWidth().clickable { setupOpen = !setupOpen }, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.setup_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.setup_progress, ready.count { it }, ready.size),
                    color = if (ready.all { it }) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(if (setupOpen) "▲" else "▼", Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.primary)
            }
            if (setupOpen) {
            SetupRow(R.string.setup_admin, R.string.setup_admin_body, adminOn, if (adminOn) R.string.btn_remove else R.string.btn_allow) {
                if (adminOn) removeAdmin() else showDisclosure = true
            }
            SetupRow(R.string.setup_camera, R.string.setup_camera_body, cameraOn, R.string.btn_allow) { reqCamera.launch(Manifest.permission.CAMERA) }
            SetupRow(R.string.setup_location, R.string.setup_location_body, locationOn, R.string.btn_allow) {
                reqLocation.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            SetupRow(R.string.setup_notif, R.string.setup_notif_body, notifOn, R.string.btn_allow) {
                if (Build.VERSION.SDK_INT >= 33) reqNotif.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            SetupRow(R.string.setup_overlay, R.string.setup_overlay_body, overlayOn, R.string.btn_open) {
                ctx.openSafely(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            }
            SetupRow(R.string.setup_exact, R.string.setup_exact_body, exactOn, R.string.btn_allow) { ctx.openExactAlarmSettings() }
            if (hasAutostartScreen()) SetupRow(R.string.setup_autostart, R.string.setup_autostart_body, null, R.string.btn_open) { ctx.openAutostartSettings() }
            SetupRow(R.string.setup_battery, R.string.setup_battery_body, batteryOn, R.string.btn_open) {
                ctx.openAppBatterySettings()
            }
            }
        }

        HrezCard {
            Text(stringResource(R.string.last_result), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val r = remember(tick, rev, photos.size) { Prefs.result(ctx) }
            val line = when {
                r == null -> stringResource(R.string.result_none)
                r.first == "ok" -> stringResource(R.string.result_ok)
                else -> stringResource(R.string.result_fail) + ": " + r.first.removePrefix("fail:")
            }
            Muted(line + (if (r != null) "  ·  " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.second)) else ""))
            Button(
                onClick = {
                    runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, CaptureService::class.java)) }
                        .onFailure { Prefs.setResult(ctx, false, it.javaClass.simpleName) }
                    rev++
                },
                enabled = cameraOn && premium, modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.test_capture)) }
        }

        EmailCard(tick, rev)

        Text(stringResource(R.string.gallery_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (photos.isEmpty()) Muted(stringResource(R.string.gallery_empty))
        photos.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p -> IntruderThumb(p, Modifier.weight(1f).clickable { viewing = p }) }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }

    if (showSounds) AlarmSoundDialog(sound, onPick = { Prefs.setAlarmSound(ctx, it); sound = it }, onPickFile = { pickFile.launch("audio/*") }, onClose = { showSounds = false })

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false },
            title = { Text(stringResource(R.string.disclosure_title)) },
            text = { Text(stringResource(R.string.disclosure_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDisclosure = false
                    reqAdmin.launch(
                        Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin)
                            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, ctx.getString(R.string.setup_admin_body)),
                    )
                }) { Text(stringResource(R.string.btn_continue)) }
            },
            dismissButton = { TextButton(onClick = { showDisclosure = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    viewing?.let { p -> IntruderDialog(p, onClose = { viewing = null }, onDelete = { photoToDelete = p.ts; deletePhoto() }) }
}

@Composable
private fun AlarmSoundDialog(current: String, onPick: (String) -> Unit, onPickFile: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var playing by remember { mutableStateOf<String?>(null) }
    val holder = remember { arrayOfNulls<MediaPlayer>(1) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { runCatching { holder[0]?.release() }; holder[0] = null } }
    fun stopPreview() { runCatching { holder[0]?.stop() }; runCatching { holder[0]?.release() }; holder[0] = null; playing = null }
    fun preview(id: String) {
        val wasPlaying = playing == id
        stopPreview()
        if (wasPlaying) return
        runCatching {
            val mp = MediaPlayer()
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            if (id == AlarmSounds.CUSTOM) mp.setDataSource(AlarmSounds.customFile(ctx).path)
            else ctx.resources.openRawResourceFd(AlarmSounds.raw(id)).use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            mp.setOnCompletionListener { stopPreview() }
            mp.prepare(); mp.start()
            holder[0] = mp; playing = id
        }.onFailure { stopPreview() }
    }
    @Composable
    fun Row1(id: String, label: Int, canPlay: Boolean, extra: @Composable () -> Unit = {}) {
        Row(
            Modifier.fillMaxWidth().selectable(current == id, role = Role.RadioButton) {
                if (id == AlarmSounds.CUSTOM && !AlarmSounds.hasCustom(ctx)) onPickFile() else onPick(id)
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = current == id, onClick = null)
            Text(stringResource(label), Modifier.weight(1f).padding(start = 10.dp, top = 10.dp, bottom = 10.dp))
            extra()
            if (canPlay) TextButton(onClick = { preview(id) }) { Text(if (playing == id) "■" else "▶") }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.alarm_choose)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                AlarmSounds.builtIn.forEach { sd -> Row1(sd.id, sd.label, canPlay = true) }
                Row1(AlarmSounds.CUSTOM, R.string.snd_custom, canPlay = AlarmSounds.hasCustom(ctx), extra = {
                    TextButton(onClick = onPickFile) { Text(stringResource(R.string.snd_custom_pick)) }
                })
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}

@Composable
private fun SetupRow(title: Int, body: Int, on: Boolean?, action: Int, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (if (on == true) "✓ " else "") + stringResource(title), Modifier.weight(1f), fontWeight = FontWeight.SemiBold,
                color = if (on == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
            if (on != true || action == R.string.btn_remove) OutlinedButton(onClick = onClick) { Text(stringResource(action)) }
        }
        Muted(stringResource(body))
    }
}

@Composable
private fun IntruderThumb(p: Intruder, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, p.ts) {
        value = withContext(Dispatchers.IO) { runCatching { Images.decode(IntruderStore(ctx).read(p), sample = 4, rotation = p.rotation) }.getOrNull() }
    }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp))) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun IntruderDialog(p: Intruder, onClose: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, p.ts) {
        value = withContext(Dispatchers.IO) { runCatching { Images.decode(IntruderStore(ctx).read(p), sample = 2, rotation = p.rotation) }.getOrNull() }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(DateFormat.getDateTimeInstance().format(Date(p.ts))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }
                if (p.lat != null && p.lng != null) {
                    OutlinedButton(onClick = { ctx.openUrl("geo:${p.lat},${p.lng}?q=${p.lat},${p.lng}") }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.open_maps)) }
                } else Muted(stringResource(R.string.no_location))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
        dismissButton = { TextButton(onClick = onDelete) { Text(stringResource(R.string.del), color = MaterialTheme.colorScheme.error) } },
    )
}

@Composable
private fun EmailCard(tick: Int, rev: Int) {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var verified by remember { mutableStateOf(AlertStore.load(ctx)) }
    var email by remember { mutableStateOf(verified?.email ?: "") }
    var code by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var mailRev by remember { mutableIntStateOf(0) }
    val last = remember(tick, rev, mailRev) { P2.mailResult(ctx) }
    val installId = remember { P2.installId(ctx) }
    // Removing the address would stop the alerts reaching the owner.
    val changeEmail = rememberLockGate { AlertStore.clear(ctx); verified = null; codeSent = false; code = "" }
    val lang = remember { P2.lang(ctx) ?: java.util.Locale.getDefault().language }
    fun toast(id: Int) = android.widget.Toast.makeText(ctx, id, android.widget.Toast.LENGTH_LONG).show()

    HrezCard {
        Text(stringResource(R.string.em_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Muted(stringResource(R.string.em_sub))
        val v = verified
        if (v != null) {
            Text(stringResource(R.string.em_verified, v.email), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            val err = withContext(Dispatchers.IO) { runCatching { Relay.sendAlert(v, installId, lang, System.currentTimeMillis(), null, null, null, test = true) }.exceptionOrNull() }
                            P2.setMailResult(ctx, err == null, err?.message ?: "")
                            busy = false; mailRev++
                            toast(if (err == null) R.string.em_ok else R.string.em_failed)
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.em_test)) }
                OutlinedButton(onClick = changeEmail) { Text(stringResource(R.string.em_change)) }
            }
        } else {
            androidx.compose.material3.OutlinedTextField(
                email, { email = it.trim(); codeSent = false }, label = { Text(stringResource(R.string.em_address)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Email),
            )
            Button(
                enabled = !busy, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (!Relay.EMAIL.matches(email)) { toast(R.string.em_bad_address); return@Button }
                    busy = true
                    scope.launch {
                        val err = withContext(Dispatchers.IO) { runCatching { Relay.requestCode(email, installId, lang) }.exceptionOrNull() }
                        busy = false
                        if (err == null) { codeSent = true; toast(R.string.em_code_sent) } else toast(R.string.em_failed)
                    }
                },
            ) { Text(stringResource(R.string.em_send_code)) }
            if (codeSent) {
                androidx.compose.material3.OutlinedTextField(
                    code, { code = it.filter(Char::isDigit).take(8) }, label = { Text(stringResource(R.string.em_code)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                )
                Button(
                    enabled = !busy && code.length >= 6, modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { runCatching { Relay.verify(email, installId, code) } }
                            busy = false
                            val token = res.getOrNull()
                            when {
                                res.isFailure -> toast(R.string.em_failed)
                                token == null -> toast(R.string.em_bad_code)
                                else -> { VerifiedEmail(email, token).also { AlertStore.save(ctx, it); verified = it }; code = "" }
                            }
                        }
                    },
                ) { Text(stringResource(R.string.em_verify)) }
            }
        }
        val line = when {
            last == null -> stringResource(R.string.em_not_set)
            last.first == "ok" -> stringResource(R.string.em_ok)
            else -> stringResource(R.string.last_email_failed) + ": " + last.first.removePrefix("fail:")
        }
        Muted(stringResource(R.string.last_email) + ": " + line)
    }
}
