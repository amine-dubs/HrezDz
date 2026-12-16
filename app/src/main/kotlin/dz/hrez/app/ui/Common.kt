package dz.hrez.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dz.hrez.app.R

// Palette: ink green, warm paper, saffron, and one alarm red kept for emergencies only.
val Green = Color(0xFF0F5C47)
val GreenDark = Color(0xFF63D3A8)
val Red = Color(0xFFC8372D)
val Ink = Color(0xFF10261F)
val Paper = Color(0xFFF6F1E7)
val Saffron = Color(0xFFE8A33D)

@Composable
fun HrezCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun Title(text: String) = Text(
    text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground,
    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
)

/** Small spaced label above a group, like a printed form heading. */
@Composable
fun Eyebrow(text: String) = Text(
    text.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
    fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
)

/** A step number in a ring that fills in once the step is done. */
@Composable
fun StepBadge(n: Int, done: Boolean) {
    val c = MaterialTheme.colorScheme
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(if (done) c.primary else Color.Transparent)
            .border(1.5.dp, if (done) c.primary else c.outline, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(n.toString(), color = if (done) c.onPrimary else c.onSurfaceVariant, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif) }
}

@Composable
fun Progress(done: Int, total: Int) {
    LinearProgressIndicator(
        progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.secondaryContainer, drawStopIndicator = {},
    )
}

/**
 * The Hrez mark: an eight-point protective star (a khatem, common in Maghreb ornament) with a keyhole.
 * "Hirz" means amulet; the keyhole says lock. Same geometry as the launcher icon and website/logo.svg.
 */
@Composable
fun HrezMark(size: Dp, plate: Color? = Ink, star: Color = Saffron, keyhole: Color = Ink) {
    Canvas(Modifier.size(size)) {
        val u = this.size.minDimension / 108f
        if (plate != null) drawRoundRect(plate, cornerRadius = CornerRadius(26f * u), size = this.size)
        fun poly(vararg v: Float) = Path().apply { moveTo(v[0] * u, v[1] * u); for (i in 2 until v.size step 2) lineTo(v[i] * u, v[i + 1] * u); close() }
        drawPath(poly(32f, 32f, 76f, 32f, 76f, 76f, 32f, 76f), star)
        drawPath(poly(54f, 22.9f, 85.1f, 54f, 54f, 85.1f, 22.9f, 54f), star)
        drawCircle(keyhole, 7.2f * u, Offset(54f * u, 49.5f * u))
        drawPath(poly(50.6f, 53f, 57.4f, 53f, 59.6f, 67f, 48.4f, 67f), keyhole)
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Bumps every time the app returns to the foreground, so permission and admin status re-read after Settings. */
@Composable
fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

fun Context.openSafely(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.dialer_fail, Toast.LENGTH_SHORT).show()
    }
}

/**
 * Opens this app's own battery page. Phones differ, so try the most specific screens first and fall back:
 * the system per-app "Battery details", Xiaomi's per-app battery saver, the app info page, then the general list.
 */
fun Context.openAppBatterySettings() {
    val pkg = packageName
    val miui = Intent().setClassName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
        .putExtra("package_name", pkg).putExtra("package_label", applicationInfo.loadLabel(packageManager).toString())
    val system = Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL").setData(Uri.parse("package:$pkg"))
    val details = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(Uri.parse("package:$pkg"))
    val list = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    val xiaomi = android.os.Build.MANUFACTURER.lowercase().let { "xiaomi" in it || "redmi" in it || "poco" in it }
    val attempts = if (xiaomi) listOf(miui, system, details, list) else listOf(system, miui, details, list)
    for (i in attempts) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { }
    }
    Toast.makeText(this, R.string.dialer_fail, Toast.LENGTH_SHORT).show()
}

fun Context.canScheduleExactAlarms(): Boolean =
    android.os.Build.VERSION.SDK_INT < 31 || getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms()

fun Context.openExactAlarmSettings() {
    if (android.os.Build.VERSION.SDK_INT >= 31) {
        try {
            startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (_: Exception) { }
    }
    openSafely(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
}

/**
 * Whether the maker's autostart switch is on, or null where it cannot be read.
 * Xiaomi, Redmi and Poco keep it as app-op 10008, readable through a hidden method; if Android
 * blocks that method the answer is simply null. Other makers give apps no way to read it.
 */
fun Context.autostartOn(): Boolean? {
    val m = android.os.Build.MANUFACTURER.lowercase()
    if (listOf("xiaomi", "redmi", "poco").none { it in m }) return null
    return try {
        val ops = getSystemService(android.app.AppOpsManager::class.java)
        val check = android.app.AppOpsManager::class.java.getMethod(
            "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java,
        )
        (check.invoke(ops, 10008, applicationInfo.uid, packageName) as Int) == android.app.AppOpsManager.MODE_ALLOWED
    } catch (e: Throwable) {
        null
    }
}

/** Phone makers that add their own "autostart" switch. Most cannot be read (see autostartOn), so the app points to it. */
fun hasAutostartScreen(): Boolean = android.os.Build.MANUFACTURER.lowercase().let { m ->
    listOf("xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "realme", "oneplus", "vivo", "iqoo", "asus", "meizu", "letv", "tecno", "infinix", "itel").any { it in m }
}

fun Context.openAutostartSettings() {
    fun c(pkg: String, cls: String) = Intent().setClassName(pkg, cls)
    val attempts = listOf(
        c("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
        Intent("miui.intent.action.APP_PERM_EDITOR").setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity").putExtra("extra_pkgname", packageName),
        c("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        c("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
        c("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        c("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        c("com.oplus.safecenter", "com.oplus.safecenter.startupapp.view.StartupAppListActivity"),
        c("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.PurviewTabActivity"),
        c("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity"),
        c("com.letv.android.letvsafe", "com.letv.android.letvsafe.AutobootManageActivity"),
        c("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        c("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
        c("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
        c("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        c("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        c("com.asus.mobilemanager", "com.asus.mobilemanager.autostart.AutoStartActivity"),
        c("com.transsion.phonemaster", "com.cyin.himgr.autostart.AutoStartActivity"),
        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")),
    )
    for (i in attempts) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return } catch (_: Exception) { }
    }
    Toast.makeText(this, R.string.dialer_fail, Toast.LENGTH_SHORT).show()
}

fun Context.dial(number: String) = openSafely(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
fun Context.openUrl(url: String) = openSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

fun Context.copyText(text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("hrez", text))
    Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
}

/** One line of text that gets smaller when it does not fit, for tab names and the install ID. */
@Composable
fun OneLineText(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier, color: Color = Color.Unspecified) {
    var scale by remember(text, style) { androidx.compose.runtime.mutableFloatStateOf(1f) }
    Text(
        text, modifier, color = color, style = style.copy(fontSize = style.fontSize * scale, letterSpacing = style.letterSpacing * scale),
        maxLines = 1, softWrap = false, onTextLayout = { if (it.hasVisualOverflow && scale > 0.6f) scale -= 0.05f },
    )
}
