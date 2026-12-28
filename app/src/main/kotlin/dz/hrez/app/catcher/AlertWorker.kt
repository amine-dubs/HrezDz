package dz.hrez.app.catcher

import android.content.Context
import android.graphics.Bitmap
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dz.hrez.app.R
import dz.hrez.app.data.AlertStore
import dz.hrez.app.data.Images
import dz.hrez.app.data.Intruder
import dz.hrez.app.data.IntruderStore
import dz.hrez.app.data.Locales
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.Relay
import dz.hrez.app.data.RelayException
import dz.hrez.app.data.Telegram
import dz.hrez.app.data.TelegramStore
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * Delivers one intruder photo via email relay and/or the user's own Telegram bot.
 * Each channel runs as its own job so a retry on one never sends a duplicate on the other.
 */
class AlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val ts = inputData.getLong("ts", 0L)
        val channel = inputData.getString("channel") ?: CH_MAIL
        val item = IntruderStore(c).list().firstOrNull { it.ts == ts } ?: return Result.failure()
        // A photo that cannot be read must not block the alert: time and location still go out.
        val photo = try { jpegFor(item) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
        return if (channel == CH_TG) sendTelegram(c, item, photo) else sendMail(c, item, photo)
    }

    private fun sendMail(c: Context, item: Intruder, photo: ByteArray?): Result {
        val mail = AlertStore.load(c) ?: return Result.failure()
        val lang = Prefs.lang(c) ?: Locale.getDefault().language
        return try {
            Relay.sendAlert(mail, Prefs.installId(c), lang, item.ts, item.lat, item.lng, photo)
            Prefs.setMailResult(c, true)
            Result.success()
        } catch (e: RelayException) {
            Prefs.setMailResult(c, false, e.message ?: "relay")
            if (e.permanent || runAttemptCount >= 12) Result.failure() else Result.retry()
        } catch (e: Exception) {
            Prefs.setMailResult(c, false, e.javaClass.simpleName)
            if (runAttemptCount >= 12) Result.failure() else Result.retry()
        }
    }

    private fun sendTelegram(c: Context, item: Intruder, photo: ByteArray?): Result {
        val tg = TelegramStore.load(c) ?: return Result.failure()
        val text = Locales.wrap(c)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(item.ts))
        val lensLabel = text.getString(if (item.lens == "back") R.string.lens_back else R.string.lens_front)
        val caption = buildString {
            append(text.getString(R.string.tg_alert_caption, lensLabel)).append("\n").append(stamp)
            if (item.lat != null && item.lng != null) append("\nhttps://maps.google.com/?q=${item.lat},${item.lng}")
        }
        return try {
            if (photo != null) Telegram.sendPhoto(tg, photo, caption) else Telegram.sendMessage(tg, caption)
            Result.success()
        } catch (_: Exception) {
            if (runAttemptCount >= 12) Result.failure() else Result.retry()
        }
    }

    /** Applies the camera rotation so the photo is upright in the alert, and keeps it small. */
    private fun jpegFor(i: Intruder): ByteArray {
        val bmp = Images.decodeAtLeast(IntruderStore(applicationContext).read(i), 1280, rotation = i.rotation) ?: error("decode")
        val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    companion object {
        private const val CH_MAIL = "mail"
        private const val CH_TG = "tg"

        fun enqueue(ctx: Context, ts: Long) {
            val wm = WorkManager.getInstance(ctx)
            val constraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            fun schedule(channel: String) {
                val req = OneTimeWorkRequestBuilder<AlertWorker>()
                    .setInputData(workDataOf("ts" to ts, "channel" to channel))
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
                wm.enqueueUniqueWork("alert-$channel-$ts", ExistingWorkPolicy.KEEP, req)
            }
            if (AlertStore.load(ctx) != null) schedule(CH_MAIL)
            if (TelegramStore.load(ctx) != null) schedule(CH_TG)
        }
    }
}
