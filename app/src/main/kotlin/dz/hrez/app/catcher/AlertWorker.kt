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
import dz.hrez.app.data.AlertStore
import dz.hrez.app.data.Images
import dz.hrez.app.data.Intruder
import dz.hrez.app.data.IntruderStore
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.Relay
import dz.hrez.app.data.RelayException
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Emails one intruder photo through the relay. Runs only once the phone has internet, so a thief with no
 * data cannot stop it: the alert goes out as soon as the phone connects. No polling in between.
 */
class AlertWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val ts = inputData.getLong("ts", 0L)
        val v = AlertStore.load(c) ?: return Result.failure()
        val item = IntruderStore(c).list().firstOrNull { it.ts == ts } ?: return Result.failure()
        return try {
            val lang = Prefs.lang(c) ?: java.util.Locale.getDefault().language
            // A photo that cannot be read must not block the alert: time and location still go out.
            val photo = try { jpegFor(item) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
            Relay.sendAlert(v, Prefs.installId(c), lang, item.ts, item.lat, item.lng, photo)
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

    /** Applies the camera rotation so the photo is upright in the email, and keeps it small. */
    private fun jpegFor(i: Intruder): ByteArray {
        val bmp = Images.decodeAtLeast(IntruderStore(applicationContext).read(i), 1280, rotation = i.rotation) ?: error("decode")
        val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
        return ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
    }

    companion object {
        fun enqueue(ctx: Context, ts: Long) {
            if (AlertStore.load(ctx) == null) return
            val req = OneTimeWorkRequestBuilder<AlertWorker>()
                .setInputData(workDataOf("ts" to ts))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("alert-$ts", ExistingWorkPolicy.KEEP, req)
        }
    }
}
