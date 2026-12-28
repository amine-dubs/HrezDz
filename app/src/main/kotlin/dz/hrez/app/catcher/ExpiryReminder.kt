package dz.hrez.app.catcher

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dz.hrez.app.MainActivity
import dz.hrez.app.R
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Locales
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.Rules
import java.util.concurrent.TimeUnit

/** Pure scheduling rules for expiry reminders, kept Android-free for unit tests. */
object ExpirySchedule {
    const val WARN_LEAD_MS = Rules.DAY

    data class Plan(val warnDelayMs: Long?, val endDelayMs: Long?)

    fun compute(until: Long, now: Long, enabled: Boolean, clockTampered: Boolean, subExpiresAt: Long = 0L): Plan {
        val target = maxOf(until, subExpiresAt)
        if (!enabled || clockTampered || target <= now) return Plan(null, null)
        val endDelay = target - now
        val warnDelay = (target - WARN_LEAD_MS) - now
        return Plan(warnDelayMs = warnDelay.takeIf { it > 0L }, endDelayMs = endDelay)
    }
}

/**
 * Schedules one-time reminders before and at Premium expiry so users with active protection
 * never get caught assuming the alarm or intruder photo is still running after day 7.
 */
object ExpiryReminder {
    private const val WORK_WARN = "expiry-warn"
    private const val WORK_END = "expiry-end"
    internal const val KIND = "kind"
    internal const val KIND_WARN = "warn"
    internal const val KIND_END = "end"

    fun sync(ctx: Context, now: Long = System.currentTimeMillis()) {
        val c = ctx.applicationContext
        val wm = WorkManager.getInstance(c)
        if (Entitlement.unreadable) return
        Entitlement.load(c)
        val s = Entitlement.state
        val enabled = Prefs.captureEnabled(c) || Prefs.alarmEnabled(c)
        val subExpiresAt = if (Rules.isSubActive(s, now)) s.subVerifiedAt + Rules.SUB_TTL else 0L
        val plan = ExpirySchedule.compute(
            until = Rules.premiumUntil(s),
            now = now,
            enabled = enabled,
            clockTampered = Rules.clockTampered(s, now),
            subExpiresAt = subExpiresAt,
        )
        if (plan.warnDelayMs != null) {
            wm.enqueueUniqueWork(
                WORK_WARN, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ExpiryWorker>()
                    .setInitialDelay(plan.warnDelayMs, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(KIND to KIND_WARN))
                    .build(),
            )
        } else wm.cancelUniqueWork(WORK_WARN)

        if (plan.endDelayMs != null) {
            wm.enqueueUniqueWork(
                WORK_END, ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<ExpiryWorker>()
                    .setInitialDelay(plan.endDelayMs, TimeUnit.MILLISECONDS)
                    .setInputData(workDataOf(KIND to KIND_END))
                    .build(),
            )
        } else wm.cancelUniqueWork(WORK_END)
    }

    fun cancel(ctx: Context) {
        val wm = WorkManager.getInstance(ctx.applicationContext)
        wm.cancelUniqueWork(WORK_WARN)
        wm.cancelUniqueWork(WORK_END)
    }
}

class ExpiryWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        if (!(Prefs.captureEnabled(c) || Prefs.alarmEnabled(c))) return Result.success()
        Entitlement.load(c)
        if (Entitlement.unreadable) return Result.success()
        val now = System.currentTimeMillis()
        val s = Entitlement.state
        val until = maxOf(Rules.premiumUntil(s), if (Rules.isSubActive(s, now)) s.subVerifiedAt + Rules.SUB_TTL else 0L)
        val kind = inputData.getString(ExpiryReminder.KIND) ?: return Result.success()
        val show = when (kind) {
            ExpiryReminder.KIND_WARN -> !Rules.clockTampered(s, now) && until > now && (until - now) <= 2 * Rules.DAY
            ExpiryReminder.KIND_END -> !Rules.isPremium(s, now)
            else -> false
        }
        if (show) notifyUser(c, kind == ExpiryReminder.KIND_WARN)
        return Result.success()
    }

    private fun notifyUser(c: Context, warning: Boolean) = runCatching {
        if (!NotificationManagerCompat.from(c).areNotificationsEnabled()) return@runCatching
        val text = Locales.wrap(c)
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel("expiry", text.getString(R.string.notif_expiry_channel), NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            c, NoticeId.EXPIRY,
            Intent(c, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        nm.notify(
            NoticeId.EXPIRY,
            NotificationCompat.Builder(c, "expiry")
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(text.getString(if (warning) R.string.notif_expiry_warn_title else R.string.notif_expiry_end_title))
                .setContentText(text.getString(if (warning) R.string.notif_expiry_warn_text else R.string.notif_expiry_end_text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text.getString(if (warning) R.string.notif_expiry_warn_text else R.string.notif_expiry_end_text)))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build(),
        )
    }
}
