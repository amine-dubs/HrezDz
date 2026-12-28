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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dz.hrez.app.R
import dz.hrez.app.catcher.AdminReceiver
import dz.hrez.app.catcher.AlarmSounds
import dz.hrez.app.data.Country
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CatchTab() {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    var rev by remember { mutableIntStateOf(0) }
    val dpm = remember { ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager }
    val admin = remember { ComponentName(ctx, AdminReceiver::class.java) }

    // Everything below re-reads on resume (after the user comes back from a Settings screen).
    val premium = remember(tick, rev, Entitlement.state) { Entitlement.isPremium(ctx) }
    val adFree = remember(tick, rev, Entitlement.state) { Entitlement.isAdFree(ctx) }
    val adminOn = remember(tick, rev) { dpm.isAdminActive(admin) }
    val cameraOn = remember(tick, rev) { ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED }
    val locationOn = remember(tick, rev) { ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED }
    val notifOn = remember(tick, rev) {
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    val overlayOn = remember(tick, rev) { Settings.canDrawOverlays(ctx) }
    val exactOn = remember(tick, rev) { ctx.canScheduleExactAlarms() }
    // Xiaomi phones report their autostart switch. Other makers with such a switch do not, so the owner is asked.
    val autostartRead = remember(tick, rev) { ctx.autostartOn() }
    val autostartScreen = remember { hasAutostartScreen() }
    var autostartSaid by remember { mutableStateOf(Prefs.autostartConfirmed(ctx)) }
    var autostartAsk by remember { mutableStateOf(false) }
    val autostartOn = autostartRead ?: if (autostartScreen) autostartSaid else null
    val batteryOn = remember(tick, rev) { ctx.getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    var enabled by remember(tick) { mutableStateOf(Prefs.captureEnabled(ctx)) }
    var breakIn by remember(tick) { mutableStateOf(Prefs.breakInEnabled(ctx)) }
    var backCam by remember(tick) { mutableStateOf(Prefs.backCameraEnabled(ctx)) }
    var threshold by remember(tick) { mutableIntStateOf(Prefs.threshold(ctx)) }
    var showDisclosure by remember { mutableStateOf(false) }
    val photos = remember(tick, rev) { IntruderStore(ctx).list() }
    var viewing by remember { mutableStateOf<Intruder?>(null) }
    // Opened from the "new photo" notification: show that photo at once.
    LaunchedEffect(PhotoToOpen.ts) {
        if (PhotoToOpen.ts != 0L) {
            viewing = IntruderStore(ctx).list().firstOrNull { it.ts == PhotoToOpen.ts }
            PhotoToOpen.ts = 0L; rev++
        }
    }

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
    val stopCapture = rememberLockGate { Prefs.setCaptureEnabled(ctx, false); Prefs.setBreakInDueAt(ctx, 0L); enabled = false; dz.hrez.app.catcher.ExpiryReminder.sync(ctx) }
    val stopBreakIn = rememberLockGate { Prefs.setBreakInEnabled(ctx, false); Prefs.setBreakInDueAt(ctx, 0L); breakIn = false }
    val stopBackCam = rememberLockGate { Prefs.setBackCameraEnabled(ctx, false); backCam = false }
    // Android removes the admin a moment later and throws if it is already gone, so refresh until the row shows it.
    var adminRemoved by remember { mutableIntStateOf(0) }
    LaunchedEffect(adminRemoved) { if (adminRemoved > 0) repeat(6) { kotlinx.coroutines.delay(500); rev++ } }
    val removeAdmin = rememberLockGate {
        runCatching { dpm.removeActiveAdmin(admin) }
        Prefs.setCaptureEnabled(ctx, false); dz.hrez.app.catcher.ExpiryReminder.sync(ctx); rev++; adminRemoved++
    }
    // Saved, so the right photo is still deleted if the screen is recreated behind the lock.
    var photoToDelete by rememberSaveable { mutableLongStateOf(0L) }
    var confirmDeleteAll by rememberSaveable { mutableStateOf(false) }
    val deletePhoto = rememberLockGate {
        val store = IntruderStore(ctx)
        store.list().firstOrNull { it.ts == photoToDelete }?.let(store::delete)
        viewing = null; rev++
    }
    val deleteAllPhotos = rememberLockGate {
        IntruderStore(ctx).deleteAll()
        viewing = null; rev++
        android.widget.Toast.makeText(ctx, R.string.gallery_deleted_all, android.widget.Toast.LENGTH_SHORT).show()
    }
    // The whole sound list is behind the lock: choosing a silent file would mute the alarm.
    val openSounds = rememberLockGate { showSounds = true }
    var alarmOn by remember(tick) { mutableStateOf(Prefs.alarmEnabled(ctx)) }
    val ready = listOfNotNull(adminOn, cameraOn, locationOn, notifOn, overlayOn, exactOn, autostartOn)
    var setupOpen by remember { mutableStateOf(!ready.all { it }) }
    val catchScroll = rememberScrollState()
    val catchScope = androidx.compose.runtime.rememberCoroutineScope()
    var setupY by remember { mutableIntStateOf(0) }
    val captureActive = enabled && adminOn && cameraOn && premium
    val alarmActive = alarmOn && adminOn && premium
    val allReady = ready.all { it }

    Column(Modifier.fillMaxSize().verticalScroll(catchScroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TitleWithHelp(stringResource(R.string.catch_title), HelpTopic.PHOTO)
        val (statusText, statusColor, statusTapSetup) = when {
            !premium -> Triple(stringResource(R.string.status_paused_premium), MaterialTheme.colorScheme.error, false)
            !allReady -> Triple(stringResource(R.string.status_setup_needed, ready.count { it }, ready.size), MaterialTheme.colorScheme.tertiary, true)
            captureActive || alarmActive -> Triple(stringResource(R.string.status_protected), MaterialTheme.colorScheme.primary, false)
            else -> Triple(stringResource(R.string.status_off), MaterialTheme.colorScheme.onSurfaceVariant, false)
        }
        androidx.compose.material3.Surface(
            shape = RoundedCornerShape(14.dp),
            color = statusColor.copy(alpha = 0.14f),
            border = androidx.compose.foundation.BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth().let { m ->
                if (statusTapSetup) m.clickable {
                    setupOpen = true
                    catchScope.launch { catchScroll.animateScrollTo(setupY) }
                } else m
            },
        ) {
            Text(
                (if (!premium) "⚠ " else if (!allReady) "● " else if (captureActive || alarmActive) "✓ " else "○ ") + statusText,
                color = statusColor,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        PremiumCard()

        HrezCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.catch_enable), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Switch(
                    checked = enabled && adminOn && cameraOn && premium,
                    onCheckedChange = { on ->
                        if (!on) { stopCapture(); return@Switch }
                        if (!(adminOn && cameraOn && premium)) return@Switch  // premium and the setup list come first
                        Prefs.setCaptureEnabled(ctx, true); enabled = true; Prefs.resetAttempts(ctx)
                        dz.hrez.app.catcher.ExpiryReminder.sync(ctx)
                    },
                )
            }
            Muted(stringResource(R.string.catch_threshold))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { n ->
                    FilterChip(selected = threshold == n, onClick = { Prefs.setThreshold(ctx, n); threshold = n }, label = { Text(stringResource(R.string.attempts_fmt, n)) })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val canBreakIn = enabled && adminOn && cameraOn && premium
                Text(
                    stringResource(R.string.catch_breakin), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    color = if (canBreakIn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    checked = breakIn && enabled && adminOn && cameraOn && premium,
                    onCheckedChange = { on ->
                        if (!on) { stopBreakIn(); return@Switch }
                        if (!premium) {
                            android.widget.Toast.makeText(ctx, R.string.alarm_locked, android.widget.Toast.LENGTH_LONG).show()
                            return@Switch
                        }
                        if (!(enabled && adminOn && cameraOn)) {
                            android.widget.Toast.makeText(ctx, R.string.catch_needs_capture, android.widget.Toast.LENGTH_LONG).show()
                            return@Switch
                        }
                        Prefs.setBreakInEnabled(ctx, true); breakIn = true
                    },
                )
            }
            Muted(stringResource(R.string.catch_breakin_note))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val canBackCam = enabled && adminOn && cameraOn && adFree
                Text(
                    stringResource(R.string.catch_back_cam), Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                    color = if (canBackCam) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Switch(
                    checked = backCam && enabled && adminOn && cameraOn && adFree,
                    onCheckedChange = { on ->
                        if (!on) { stopBackCam(); return@Switch }
                        if (!adFree) {
                            android.widget.Toast.makeText(ctx, R.string.catch_back_cam_paid, android.widget.Toast.LENGTH_LONG).show()
                            return@Switch
                        }
                        if (!(enabled && adminOn && cameraOn)) {
                            android.widget.Toast.makeText(ctx, R.string.catch_needs_capture, android.widget.Toast.LENGTH_LONG).show()
                            return@Switch
                        }
                        Prefs.setBackCameraEnabled(ctx, true); backCam = true
                    },
                )
            }
            Muted(stringResource(if (adFree) R.string.catch_back_cam_note else R.string.catch_back_cam_paid))
        }

        HrezCard {
            var alarmThreshold by remember(tick) { mutableIntStateOf(Prefs.alarmThreshold(ctx)) }
            var pendingAlarmThreshold by rememberSaveable { mutableIntStateOf(0) }
            val stopAlarm = rememberLockGate { Prefs.setAlarmEnabled(ctx, false); alarmOn = false; dz.hrez.app.catcher.ExpiryReminder.sync(ctx) }
            val raiseAlarmThreshold = rememberLockGate {
                val next = pendingAlarmThreshold
                if (next in 1..5) { Prefs.setAlarmThreshold(ctx, next); alarmThreshold = next }
                pendingAlarmThreshold = 0
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.alarm_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                HelpButton(HelpTopic.ALARM)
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
                    Prefs.setAlarmEnabled(ctx, true); alarmOn = true; Prefs.resetAttempts(ctx)
                    dz.hrez.app.catcher.ExpiryReminder.sync(ctx)
                })
            }
            if (!premium) Muted(stringResource(R.string.alarm_locked))
            else if (!adminOn) Muted(stringResource(R.string.alarm_needs))
            Muted(stringResource(R.string.alarm_threshold))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { n ->
                    FilterChip(
                        selected = alarmThreshold == n,
                        onClick = {
                            if (n > alarmThreshold) { pendingAlarmThreshold = n; raiseAlarmThreshold() }
                            else { Prefs.setAlarmThreshold(ctx, n); alarmThreshold = n }
                        },
                        label = { Text(stringResource(R.string.attempts_fmt, n)) },
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Muted(stringResource(R.string.alarm_current))
                val now = AlarmSounds.find(sound)
                Text(stringResource(now?.label ?: R.string.snd_custom), fontWeight = FontWeight.SemiBold)
                if (now != null && now.words.isNotEmpty()) Muted(isolate("«${now.words}»"))
            }
            OutlinedButton(onClick = openSounds, Modifier.fillMaxWidth()) { Text(stringResource(R.string.alarm_pick)) }
            var details by remember { mutableStateOf(false) }
            val detailsState = stringResource(if (details) R.string.state_expanded else R.string.state_collapsed)
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button) { details = !details }
                    .semantics { stateDescription = detailsState },
                verticalAlignment = Alignment.CenterVertically,
            ) {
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

        HrezCard(Modifier.onGloballyPositioned { setupY = it.positionInParent().y.toInt() }) {
            val setupState = stringResource(if (setupOpen) R.string.state_expanded else R.string.state_collapsed)
            Row(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button) { setupOpen = !setupOpen }
                    .semantics { stateDescription = setupState },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.setup_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    stringResource(R.string.setup_progress, ready.count { it }, ready.size),
                    color = if (ready.all { it }) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                HelpButton(HelpTopic.SETUP)
                Text(if (setupOpen) "▲" else "▼", Modifier.padding(start = 4.dp), color = MaterialTheme.colorScheme.primary)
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
            if (autostartScreen) {
                SetupRow(R.string.setup_autostart, R.string.setup_autostart_body, autostartOn, R.string.btn_open) {
                    ctx.openAutostartSettings(); if (autostartRead == null) autostartAsk = true
                }
                if (autostartRead == null) {
                    if (autostartAsk && !autostartSaid) {
                        Text(stringResource(R.string.setup_autostart_ask), fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { Prefs.setAutostartConfirmed(ctx, true); autostartSaid = true; autostartAsk = false }) {
                                Text(stringResource(R.string.setup_autostart_yes))
                            }
                            OutlinedButton(onClick = { autostartAsk = false }) { Text(stringResource(R.string.setup_autostart_no)) }
                        }
                    }
                    Muted(stringResource(if (autostartSaid) R.string.setup_autostart_said else R.string.setup_autostart_unknown))
                    if (autostartSaid) TextButton(onClick = { Prefs.setAutostartConfirmed(ctx, false); autostartSaid = false }) {
                        Text(stringResource(R.string.setup_autostart_undo))
                    }
                }
            }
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
            // The capture waits up to 10 s for a good location, so look again until its result lands.
            var testingSince by remember { mutableStateOf(0L) }
            LaunchedEffect(testingSince) {
                if (testingSince == 0L) return@LaunchedEffect
                while (System.currentTimeMillis() - testingSince < 20_000L) {
                    kotlinx.coroutines.delay(1_000L)
                    rev++
                    if ((Prefs.result(ctx)?.second ?: 0L) >= testingSince) break
                }
                testingSince = 0L
            }
            Button(
                onClick = {
                    testingSince = System.currentTimeMillis()
                    runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, CaptureService::class.java)) }
                        .onFailure { Prefs.setResult(ctx, false, it.javaClass.simpleName) }
                    rev++
                },
                enabled = cameraOn && premium && testingSince == 0L, modifier = Modifier.fillMaxWidth(),
            ) {
                if (testingSince != 0L) androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.test_capture))
            }
        }

        AlertsSection(tick, rev) { EmailCard(tick, rev) }
        ProtectionExtrasCard(tick)

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.gallery_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (photos.isNotEmpty()) {
                TextButton(onClick = { confirmDeleteAll = true }) {
                    Text(stringResource(R.string.gallery_delete_all), color = MaterialTheme.colorScheme.error)
                }
            }
        }
        if (photos.isEmpty()) Muted(stringResource(R.string.gallery_empty))
        photos.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p -> IntruderThumb(p, Modifier.weight(1f).clickable { viewing = p }) }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }

    if (showSounds) AlarmSoundDialog(sound, onPick = { Prefs.setAlarmSound(ctx, it); sound = it }, onPickFile = { pickFile.launch("audio/*") }, onClose = { showSounds = false })

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            text = { Text(stringResource(R.string.gallery_delete_all_confirm)) },
            confirmButton = {
                TextButton(onClick = { confirmDeleteAll = false; deleteAllPhotos() }) {
                    Text(stringResource(R.string.del), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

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

/** Keeps the punctuation of a phrase on the right side when its language runs the other way from the app's. */
private fun isolate(s: String) = "\u2068$s\u2069"

@Composable
private fun AlarmSoundDialog(current: String, onPick: (String) -> Unit, onPickFile: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val locale = ctx.resources.configuration.locales[0]
    val suggested = remember { AlarmSounds.suggested(Country.of(ctx), locale.language) }
    // Arab users see the accents first. Everyone else: the suggested voice, sirens, languages from A to Z, then the accents.
    val arabicFirst = AlarmSounds.arabicFirst(locale.language, suggested)
    val groups = if (arabicFirst) AlarmSounds.Group.entries else listOf(AlarmSounds.Group.SIREN, AlarmSounds.Group.OTHER, AlarmSounds.Group.ARABIC)
    val byName = compareBy<AlarmSounds.Sound, String>(java.text.Collator.getInstance(locale)) { ctx.getString(it.label) }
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
    fun Row1(id: String, label: Int, canPlay: Boolean, words: String = "", extra: @Composable () -> Unit = {}) {
        val playText = stringResource(if (playing == id) R.string.snd_stop else R.string.snd_play) + " " + stringResource(label)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(if (current == id) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent)
                .padding(horizontal = 8.dp).selectable(current == id, role = Role.RadioButton) {
                if (id == AlarmSounds.CUSTOM && !AlarmSounds.hasCustom(ctx)) onPickFile()
                else { onPick(id); if (playing != id) preview(id) }  // choosing a sound also lets you hear it
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = current == id, onClick = null)
            Column(Modifier.weight(1f).padding(start = 10.dp, top = 8.dp, bottom = 8.dp)) {
                Text(stringResource(label), fontWeight = if (current == id) FontWeight.Bold else FontWeight.Normal)
                if (id == suggested) Text(stringResource(R.string.snd_suggested), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (words.isNotEmpty()) Text(isolate(words), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            extra()
            if (canPlay) TextButton(onClick = { preview(id) }, Modifier.semantics { contentDescription = playText }) {
                Text(if (playing == id) "■" else "▶", style = MaterialTheme.typography.titleLarge)
            }
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.alarm_choose)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Muted(stringResource(R.string.snd_hint))
                if (!arabicFirst) AlarmSounds.find(suggested)?.let { Row1(it.id, it.label, canPlay = true, words = it.words) }
                groups.forEach { g ->
                    Text(
                        stringResource(if (g == AlarmSounds.Group.OTHER && !arabicFirst) R.string.snd_g_languages else g.label), Modifier.padding(top = 16.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                    )
                    val inGroup = AlarmSounds.builtIn.filter { it.group == g }
                    val shown = when {
                        arabicFirst -> inGroup.sortedByDescending { it.id == suggested }
                        g == AlarmSounds.Group.OTHER -> inGroup.filter { it.id != suggested }.sortedWith(byName)
                        else -> inGroup
                    }
                    shown.forEach { sd -> Row1(sd.id, sd.label, canPlay = true, words = sd.words) }
                }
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
        if (on != true) Muted(stringResource(body))  // a done step needs no explanation
    }
}

@Composable
private fun IntruderThumb(p: Intruder, modifier: Modifier) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, p.ts) {
        value = withContext(Dispatchers.IO) { runCatching { Images.decode(IntruderStore(ctx).read(p), sample = 4, rotation = p.rotation) }.getOrNull() }
    }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        Text(
            stringResource(if (p.lens == "back") R.string.lens_back_short else R.string.lens_front_short),
            style = MaterialTheme.typography.labelSmall,
            color = androidx.compose.ui.graphics.Color.White,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(4.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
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
    // The old address keeps getting alerts until a new one is verified; Cancel, or leaving the screen, keeps it.
    // Behind the lock because a new address would redirect the alerts.
    var editing by remember { mutableStateOf(false) }
    val changeEmail = rememberLockGate { editing = true; email = ""; codeSent = false; code = "" }
    fun cancelChange() { editing = false; email = verified?.email ?: ""; codeSent = false; code = "" }
    val lang = remember { P2.lang(ctx) ?: java.util.Locale.getDefault().language }
    fun toast(id: Int) = android.widget.Toast.makeText(ctx, id, android.widget.Toast.LENGTH_LONG).show()

    HrezCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.em_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            HelpButton(HelpTopic.EMAIL)
        }
        val v = verified
        if (v != null && !editing) {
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
            if (v != null) Muted(stringResource(R.string.em_keeps_old, v.email))
            androidx.compose.material3.OutlinedTextField(
                email, { email = it.trim().take(254); codeSent = false }, enabled = !busy, label = { Text(stringResource(R.string.em_address)) }, singleLine = true,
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
                    code, { code = dz.hrez.app.data.Imei.digits(it).take(8) }, enabled = !busy, label = { Text(stringResource(R.string.em_code)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                )
                Button(
                    enabled = !busy && code.length == 8, modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        busy = true
                        scope.launch {
                            val res = withContext(Dispatchers.IO) { runCatching { Relay.verify(email, installId, code) } }
                            busy = false
                            val token = res.getOrNull()
                            when {
                                res.isFailure -> toast(R.string.em_failed)
                                token == null -> toast(R.string.em_bad_code)
                                else -> { VerifiedEmail(email, token).also { AlertStore.save(ctx, it); verified = it }; code = ""; editing = false }
                            }
                        }
                    },
                ) { Text(stringResource(R.string.em_verify)) }
            }
            if (v != null) OutlinedButton(onClick = ::cancelChange, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.cancel)) }
        }
        val line = when {
            last == null -> stringResource(R.string.em_not_set)
            last.first == "ok" -> stringResource(R.string.em_ok)
            else -> stringResource(R.string.last_email_failed) + ": " + last.first.removePrefix("fail:")
        }
        Muted(stringResource(R.string.last_email) + ": " + line)
    }
}
