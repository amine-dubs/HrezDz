package dz.hrez.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Exports captured intruder photos as standard JPEGs into a user-chosen SAF folder (Drive/Nextcloud/Syncthing). */
object SafExport {
    fun fileName(ts: Long, lens: String): String {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(ts))
        val tag = if (lens == "back") "back" else "front"
        return "Hrez-$tag-$stamp.jpg"
    }

    fun hasAccess(c: Context, uriStr: String): Boolean {
        if (uriStr.isBlank()) return false
        return c.contentResolver.persistedUriPermissions.any { it.uri.toString() == uriStr && it.isWritePermission }
    }

    /** Queues export off the main thread so slow/cloud SAF providers can never stall CaptureService. */
    fun enqueue(c: Context, ts: Long) {
        if (!hasAccess(c, Prefs.safFolderUri(c))) return
        val req = OneTimeWorkRequestBuilder<SafExportWorker>()
            .setInputData(workDataOf("ts" to ts))
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("saf-$ts", ExistingWorkPolicy.KEEP, req)
    }

    /** Best-effort export; never fails the local encrypted save or alert delivery. */
    fun exportIfEnabled(c: Context, ts: Long, rawJpeg: ByteArray, rotation: Int, lens: String) = runCatching {
        val uriStr = Prefs.safFolderUri(c)
        if (!hasAccess(c, uriStr)) return@runCatching
        val tree = Uri.parse(uriStr)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val bmp = Images.decodeAtLeast(rawJpeg, 1280, rotation = rotation) ?: return@runCatching
        val scale = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val outBmp = if (scale < 1f) {
            Bitmap.createScaledBitmap(bmp, maxOf(1, (bmp.width * scale).toInt()), maxOf(1, (bmp.height * scale).toInt()), true)
        } else bmp
        val jpeg = ByteArrayOutputStream().also { outBmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        val doc = DocumentsContract.createDocument(c.contentResolver, parent, "image/jpeg", fileName(ts, lens)) ?: return@runCatching
        c.contentResolver.openOutputStream(doc)?.use { it.write(jpeg) }
    }
}

class SafExportWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val ts = inputData.getLong("ts", 0L)
        if (ts == 0L || !SafExport.hasAccess(c, Prefs.safFolderUri(c))) return Result.success()
        val item = IntruderStore(c).list().firstOrNull { it.ts == ts } ?: return Result.success()
        val raw = runCatching { IntruderStore(c).read(item) }.getOrNull() ?: return Result.success()
        SafExport.exportIfEnabled(c, item.ts, raw, item.rotation, item.lens)
        return Result.success()
    }
}
