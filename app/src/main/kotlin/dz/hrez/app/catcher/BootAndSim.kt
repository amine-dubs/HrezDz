package dz.hrez.app.catcher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.telephony.SubscriptionManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dz.hrez.app.MainActivity
import dz.hrez.app.R
import dz.hrez.app.data.AlertStore
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Locales
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.Relay
import dz.hrez.app.data.Telegram
import dz.hrez.app.data.TelegramStore
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Pure SIM-fingerprint helpers, kept Android-free for unit tests. */
object SimCheck {
    /** SHA-256 hash of sorted (slotIndex, subscriptionId) pairs. Empty string when no active SIMs exist. */
    fun hashIds(pairs: List<Pair<Int, Int>>): String {
        if (pairs.isEmpty()) return ""
        val norm = pairs.sortedWith(compareBy({ it.first }, { it.second })).joinToString(",") { "${it.first}:${it.second}" }
        return MessageDigest.getInstance("SHA-256").digest(norm.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** True if a previously saved SIM set exists and the current set differs (including SIM removal). */
    fun changed(baselineHash: String, currentHash: String): Boolean =
        baselineHash.isNotEmpty() && baselineHash != currentHash

    @SuppressLint("MissingPermission")
    fun currentHash(c: Context): String? {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null
        val sm = c.getSystemService(SubscriptionManager::class.java) ?: return null
        val list = runCatching { sm.activeSubscriptionInfoList }.getOrNull().orEmpty()
        return hashIds(list.map { it.simSlotIndex to it.subscriptionId })
    }
}

/** Optional public lock-screen contact notice ("If found, call...") with no overlay permission needed. */
object FoundNotice {
    private const val OLD_CHANNEL = "found"
    private const val CHANNEL = "found_quiet"

    fun sync(c: Context, force: Boolean = true) = runCatching {
        val msg = Prefs.foundMessage(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        // Remove the legacy channel so OEMs that elevated its importance cannot keep flashing heads-up banners.
        runCatching { nm.deleteNotificationChannel(OLD_CHANNEL) }
        if (msg.isBlank() || !NotificationManagerCompat.from(c).areNotificationsEnabled()) {
            nm.cancel(NoticeId.FOUND)
            return@runCatching
        }
        // Avoid re-posting an already visible notice on app open so OEMs never flash a heads-up banner.
        if (!force && runCatching {
                nm.activeNotifications.any { it.id == NoticeId.FOUND && it.notification.channelId == CHANNEL }
            }.getOrDefault(false)
        ) {
            return@runCatching
        }
        val text = Locales.wrap(c)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, text.getString(R.string.found_channel), NotificationManager.IMPORTANCE_LOW).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setSound(null, null)
                enableVibration(false)
            },
        )
        val open = PendingIntent.getActivity(
            c, NoticeId.FOUND,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            NoticeId.FOUND,
            NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(text.getString(R.string.found_notif_title))
                .setContentText(msg)
                .setStyle(NotificationCompat.BigTextStyle().bigText(msg))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setOngoing(true)
                .setContentIntent(open)
                .build(),
        )
    }

    fun clear(c: Context) {
        runCatching { c.getSystemService(NotificationManager::class.java).cancel(NoticeId.FOUND) }
    }
}

/** Re-posts the "If found" notice, refreshes expiry reminders, and schedules post-boot alert checks. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        FoundNotice.sync(context)
        ExpiryReminder.sync(context)
        dz.hrez.app.data.Billing.ensureSync(context)
        if ((Prefs.restartAlertEnabled(context) || Prefs.simAlertEnabled(context)) && Entitlement.isPremium(context)) {
            val req = OneTimeWorkRequestBuilder<BootWorker>()
                .setInitialDelay(30, TimeUnit.SECONDS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf("ts" to System.currentTimeMillis()))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("boot-check", ExistingWorkPolicy.REPLACE, req)
        }
    }
}

/** Sends optional phone-restarted and SIM-change alerts without touching the camera from boot (API 35–37 safe). */
class BootWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        if (!Entitlement.isPremium(c)) return Result.success()
        val ts = inputData.getLong("ts", System.currentTimeMillis())
        val loc = lastKnownLocation(c)
        val lang = Prefs.lang(c) ?: Locale.getDefault().language
        val text = Locales.wrap(c)

        var retryNeeded = false
        if (Prefs.restartAlertEnabled(c)) {
            if (!sendEvent(c, "restart", text.getString(R.string.evt_restart_msg), ts, loc, lang)) retryNeeded = true
        }
        if (Prefs.simAlertEnabled(c)) {
            val current = SimCheck.currentHash(c)
            val baseline = Prefs.simHash(c)
            if (current != null && SimCheck.changed(baseline, current)) {
                if (sendEvent(c, "sim", text.getString(R.string.evt_sim_msg), ts, loc, lang)) {
                    Prefs.setSimHash(c, current)
                } else retryNeeded = true
            }
        }
        return if (retryNeeded && runAttemptCount < 6) Result.retry() else Result.success()
    }

    private fun sendEvent(c: Context, kind: String, headline: String, ts: Long, loc: Location?, lang: String): Boolean {
        val mail = AlertStore.load(c)
        val tg = TelegramStore.load(c)
        if (mail == null && tg == null) return true
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(Date(ts))
        val body = buildString {
            append(headline).append("\n\n").append(stamp)
            if (loc != null) append("\nhttps://maps.google.com/?q=${loc.latitude},${loc.longitude}")
        }
        var ok = true
        val tgKey = "boot_${kind}_tg"
        if (tg != null && Prefs.bootSentTs(c, tgKey) != ts) {
            runCatching { Telegram.sendMessage(tg, body) }
                .onSuccess { Prefs.setBootSentTs(c, tgKey, ts) }
                .onFailure { ok = false }
        }
        val mailKey = "boot_${kind}_mail"
        if (mail != null && Prefs.bootSentTs(c, mailKey) != ts) {
            try {
                Relay.sendAlert(mail, Prefs.installId(c), lang, ts, loc?.latitude, loc?.longitude, null, test = false, kind = kind)
                Prefs.setBootSentTs(c, mailKey, ts)
            } catch (e: dz.hrez.app.data.RelayException) {
                if (e.permanent) Prefs.setBootSentTs(c, mailKey, ts) else ok = false
            } catch (_: Exception) {
                ok = false
            }
        }
        return ok
    }

    @SuppressLint("MissingPermission")
    private fun lastKnownLocation(c: Context): Location? {
        val fine = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val lm = c.getSystemService(LocationManager::class.java)
        return runCatching { lm.getProviders(true).mapNotNull { lm.getLastKnownLocation(it) }.maxByOrNull { it.time } }.getOrNull()
    }
}
