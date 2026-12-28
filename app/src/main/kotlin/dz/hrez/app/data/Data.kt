package dz.hrez.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.util.AtomicFile
import androidx.exifinterface.media.ExifInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import dz.hrez.app.catcher.AlarmSounds

/** AES-256-GCM with a non-exportable Android Keystore key. Needs no unlock, so capture works on a locked phone. */
object Crypto {
    private const val ALIAS = "hrez_vault_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    fun decrypt(data: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        return c.doFinal(data, 12, data.size - 12)
    }

    fun deleteKey() {
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }
}

/** Keeps numbers and dates reading left to right inside Arabic text, which would otherwise reverse their groups. */
fun ltr(s: String) = if (s.isEmpty()) s else "\u2066$s\u2069"

object Imei {
    /** Only the digits, as 0-9: an Arabic keyboard can type ٠-٩. */
    fun digits(s: String) = s.mapNotNull { c -> Character.digit(c, 10).takeIf { it >= 0 } }.joinToString("")

    fun luhn(s: String): Boolean {
        var sum = 0
        for ((i, ch) in s.reversed().withIndex()) {
            var d = ch - '0'
            if (i % 2 == 1) { d *= 2; if (d > 9) d -= 9 }
            sum += d
        }
        return sum % 10 == 0
    }

    enum class State { EMPTY, LENGTH, BAD, OK }

    fun state(raw: String): State {
        val d = digits(raw)
        return when {
            d.isEmpty() -> State.EMPTY
            d.length != 15 -> State.LENGTH
            d.all { it == d[0] } -> State.BAD  // 000000000000000 passes the checksum
            luhn(d) -> State.OK
            else -> State.BAD
        }
    }

    /** For showing and printing only: copy the plain digits. */
    fun format(raw: String): String {
        val d = digits(raw)
        return ltr(if (d.length == 15) "${d.substring(0, 2)} ${d.substring(2, 8)} ${d.substring(8, 14)} ${d.substring(14)}" else d)
    }
}

/** Checks for what the owner fills in. */
object Inputs {
    val FIRST_DAY: LocalDate = LocalDate.of(2000, 1, 1)
    private val MOMENT = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)

    /** A real day between 2000 and today, written 2026-12-14; null otherwise. */
    fun day(s: String, today: LocalDate = LocalDate.now()): LocalDate? =
        runCatching { LocalDate.parse(s) }.getOrNull()?.takeIf { it in FIRST_DAY..today }

    /** A real moment between 2000 and now, written 2026-12-14 21:30; null otherwise. */
    fun moment(s: String, now: LocalDateTime = LocalDateTime.now()): LocalDateTime? =
        runCatching { LocalDateTime.parse(s, MOMENT) }.getOrNull()?.takeIf { it >= FIRST_DAY.atStartOfDay() && it <= now }

    fun format(t: LocalDateTime): String = MOMENT.format(t)

    /** Serial and ID card numbers: letters, digits and - / . or space. */
    fun reference(s: String, max: Int) = s.mapNotNull { c ->
        val d = Character.digit(c, 10)
        when {
            c.isDigit() && d >= 0 -> '0' + d
            c.isLetter() || c in "-/. " -> c
            else -> null
        }
    }.joinToString("").take(max)

    fun hasLetter(s: String) = s.any { it.isLetter() }
    fun hasText(s: String) = s.any { it.isLetterOrDigit() }
}

data class Phone(
    val id: String,
    val name: String,
    val imei1: String,
    val imei2: String = "",
    val serial: String = "",
    val purchase: String = "",
    val note: String = "",
    val created: Long = System.currentTimeMillis(),
)

/** True if the file exists or has a legacy AtomicFile backup waiting to be recovered. */
internal fun hasAtomicFile(file: File): Boolean =
    file.exists() || File(file.parentFile, "${file.name}.bak").exists()

internal fun readAtomic(file: File): ByteArray = AtomicFile(file).readFully()

/** Writes [bytes] atomically so a crash halfway cannot leave a truncated or corrupted file. */
internal fun writeAtomic(file: File, bytes: ByteArray) {
    val af = AtomicFile(file)
    val out = af.startWrite()
    try {
        out.write(bytes)
        af.finishWrite(out)
    } catch (e: Throwable) {
        af.failWrite(out)
        throw e
    }
}

sealed class VaultRead {
    data class Ok(val phones: List<Phone>) : VaultRead()
    data object Unreadable : VaultRead()
}

/** Pure guarded read helper shared by encrypted stores so a read error is never confused with a missing file. */
internal fun <T> readGuarded(exists: () -> Boolean, read: () -> T, empty: T): Pair<T, Boolean> {
    if (!exists()) return empty to true
    return try {
        read() to true
    } catch (_: Throwable) {
        empty to false
    }
}

/** Pure JSON codec for [VaultStore], kept Android-free for unit tests. */
object VaultCodec {
    fun encode(list: List<Phone>): String {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("name", it.name).put("imei1", it.imei1).put("imei2", it.imei2)
                    .put("serial", it.serial).put("purchase", it.purchase).put("note", it.note).put("created", it.created),
            )
        }
        return arr.toString()
    }

    fun decode(json: String): List<Phone> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Phone(
                o.getString("id"), o.getString("name"), o.getString("imei1"), o.optString("imei2"),
                o.optString("serial"), o.optString("purchase"), o.optString("note"), o.optLong("created"),
            )
        }.sortedBy { it.created }
    }
}

class VaultStore(private val ctx: Context) {
    private val file get() = File(ctx.filesDir, "vault.enc")

    /** Separates a missing vault (empty) from an unreadable one, so callers never overwrite saved phones after an error. */
    fun read(): VaultRead {
        val (phones, ok) = readGuarded(
            exists = { hasAtomicFile(file) },
            read = { VaultCodec.decode(String(Crypto.decrypt(readAtomic(file)))) },
            empty = emptyList(),
        )
        return if (ok) VaultRead.Ok(phones) else VaultRead.Unreadable
    }

    /** Convenience read for display-only callers; never pass its result straight into a write. */
    fun load(): List<Phone> = (read() as? VaultRead.Ok)?.phones.orEmpty()

    private fun write(list: List<Phone>) {
        writeAtomic(file, Crypto.encrypt(VaultCodec.encode(list).toByteArray()))
    }

    /** Returns false without writing if the existing vault cannot be read. */
    fun addAll(new: List<Phone>): Boolean {
        val current = read() as? VaultRead.Ok ?: return false
        write(current.phones + new)
        return true
    }

    /** Returns false without writing if the existing vault cannot be read. */
    fun upsert(p: Phone): Boolean {
        val current = read() as? VaultRead.Ok ?: return false
        write(current.phones.filter { it.id != p.id } + p)
        return true
    }

    /** Returns false without deleting anything if the existing vault cannot be read. */
    fun delete(id: String): Boolean {
        val current = read() as? VaultRead.Ok ?: return false
        write(current.phones.filter { it.id != id })
        ProofStore(ctx).deleteAllFor(id)
        return true
    }
}

data class Proof(val file: File, val kind: String, val ts: Long)

/** Ownership-proof photos: compressed to about 300 KB, encrypted. They leave the phone only in a backup the owner makes. */
class ProofStore(private val ctx: Context) {
    private val dir get() = File(ctx.filesDir, "proof").apply { mkdirs() }

    fun list(phoneId: String): List<Proof> =
        dir.listFiles { f -> f.name.startsWith("$phoneId.") }.orEmpty().sortedBy { it.name }
            .map { f -> f.name.split(".").let { Proof(f, it.getOrElse(1) { "other" }, it.getOrNull(2)?.toLongOrNull() ?: 0L) } }

    /** False if this very photo is already here (a backup restored twice). */
    fun add(phoneId: String, kind: String, jpeg: ByteArray, ts: Long = System.currentTimeMillis()): Boolean {
        val f = File(dir, "$phoneId.$kind.$ts.enc")
        if (hasAtomicFile(f)) return false
        writeAtomic(f, Crypto.encrypt(jpeg))
        return true
    }

    fun read(p: Proof): ByteArray = Crypto.decrypt(readAtomic(p.file))
    fun delete(p: Proof) {
        p.file.delete()
        File(p.file.parentFile, "${p.file.name}.bak").delete()
    }
    fun deleteAllFor(phoneId: String) { list(phoneId).forEach(::delete) }
}

object Images {
    /** Decodes, applies EXIF rotation, scales to 1600 px and compresses to about 300 KB. */
    fun compress(ctx: Context, uri: Uri): ByteArray? {
        val resolver = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 3200) sample *= 2
        var bmp = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val rot = resolver.openInputStream(uri)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } ?: 0
        val scale = minOf(1f, 1600f / maxOf(bmp.width, bmp.height))
        val m = Matrix().apply { postScale(scale, scale); postRotate(rot.toFloat()) }
        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        var q = 80
        var out: ByteArray
        do {
            val bos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, q, bos)
            out = bos.toByteArray()
            q -= 10
        } while (out.size > 300 * 1024 && q >= 30)
        return out
    }

    /** The largest power-of-two sample that keeps the long side at least [minSide] pixels (1 = full size). */
    fun sampleFor(longSide: Int, minSide: Int): Int {
        var s = 1
        while (minSide > 0 && longSide / (s * 2) >= minSide) s *= 2
        return s
    }

    /** Decodes no bigger than needed for a [minSide]-pixel copy, so a 32 MP front camera does not run out of memory. */
    fun decodeAtLeast(bytes: ByteArray, minSide: Int, rotation: Int = 0): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        return decode(bytes, sampleFor(maxOf(o.outWidth, o.outHeight), minSide), rotation)
    }

    fun decode(bytes: ByteArray, sample: Int = 1, rotation: Int = 0): Bitmap? {
        val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        if (rotation == 0) return b
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
    }
}

data class Intruder(val ts: Long, val lat: Double?, val lng: Double?, val rotation: Int, val photo: File, val meta: File, val lens: String = "front")

class IntruderStore(private val ctx: Context) {
    private val dir get() = File(ctx.filesDir, "intruders").apply { mkdirs() }

    fun save(ts: Long, jpeg: ByteArray, rotation: Int, lat: Double?, lng: Double?, lens: String = "front") {
        writeAtomic(File(dir, "$ts.jpg.enc"), Crypto.encrypt(jpeg))
        val meta = JSONObject().put("ts", ts).put("rotation", rotation).put("lens", lens)
        if (lat != null && lng != null) meta.put("lat", lat).put("lng", lng)
        writeAtomic(File(dir, "$ts.meta.enc"), Crypto.encrypt(meta.toString().toByteArray()))
    }

    fun list(): List<Intruder> = dir.listFiles { f -> f.name.endsWith(".meta.enc") }.orEmpty().mapNotNull { mf ->
        runCatching {
            val o = JSONObject(String(Crypto.decrypt(readAtomic(mf))))
            val ts = o.getLong("ts")
            Intruder(
                ts, if (o.has("lat")) o.getDouble("lat") else null, if (o.has("lng")) o.getDouble("lng") else null,
                o.optInt("rotation"), File(dir, "$ts.jpg.enc"), mf, o.optString("lens", "front"),
            )
        }.getOrNull()
    }.sortedByDescending { it.ts }

    fun read(i: Intruder): ByteArray = Crypto.decrypt(readAtomic(i.photo))
    fun delete(i: Intruder) {
        i.photo.delete()
        File(i.photo.parentFile, "${i.photo.name}.bak").delete()
        i.meta.delete()
        File(i.meta.parentFile, "${i.meta.name}.bak").delete()
    }
    fun deleteAll() {
        dir.listFiles().orEmpty().forEach { it.delete() }
    }
}

/** Small settings store. Nothing here is secret. */
object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("hrez", Context.MODE_PRIVATE)

    /** Random per install. Shown to the user so the owner can issue an activation code for it; carries no personal data. */
    fun installId(c: Context): String {
        sp(c).getString("installId", null)?.let { return it }
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val rnd = java.security.SecureRandom()
        val id = (1..10).map { alphabet[rnd.nextInt(alphabet.length)] }.joinToString("")
        sp(c).edit().putString("installId", id).apply()
        return id
    }

    fun setInstallId(c: Context, v: String) = sp(c).edit().putString("installId", v).apply()

    fun lang(c: Context): String? = sp(c).getString("lang", null)
    fun setLang(c: Context, v: String?) = sp(c).edit().apply { if (v == null) remove("lang") else putString("lang", v) }.apply()

    fun captureEnabled(c: Context) = sp(c).getBoolean("capture", false)
    fun setCaptureEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("capture", v).apply()

    fun breakInEnabled(c: Context) = sp(c).getBoolean("breakIn", false)
    fun setBreakInEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("breakIn", v).apply()
    fun backCameraEnabled(c: Context) = sp(c).getBoolean("backCam", false)
    fun setBackCameraEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("backCam", v).apply()
    fun breakInDueAt(c: Context) = sp(c).getLong("breakInDueAt", 0L)
    fun setBreakInDueAt(c: Context, v: Long) = sp(c).edit().putLong("breakInDueAt", v).apply()

    fun discreetMode(c: Context) = sp(c).getBoolean("discreet", false)
    fun setDiscreetMode(c: Context, v: Boolean) = sp(c).edit().putBoolean("discreet", v).apply()
    fun foundMessage(c: Context): String = sp(c).getString("foundMsg", "") ?: ""
    fun setFoundMessage(c: Context, v: String) = sp(c).edit().putString("foundMsg", v.trim().take(160)).apply()
    fun safFolderUri(c: Context): String = sp(c).getString("safUri", "") ?: ""
    fun setSafFolderUri(c: Context, v: String) = sp(c).edit().putString("safUri", v).apply()
    fun restartAlertEnabled(c: Context) = sp(c).getBoolean("restartAlert", false)
    fun setRestartAlertEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("restartAlert", v).apply()
    fun simAlertEnabled(c: Context) = sp(c).getBoolean("simAlert", false)
    fun setSimAlertEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("simAlert", v).apply()
    fun simHash(c: Context): String = sp(c).getString("simHash", "") ?: ""
    fun setSimHash(c: Context, v: String) = sp(c).edit().putString("simHash", v).apply()
    fun bootSentTs(c: Context, key: String): Long = sp(c).getLong(key, 0L)
    fun setBootSentTs(c: Context, key: String, ts: Long) = sp(c).edit().putLong(key, ts).apply()
    fun pendingPhotoTs(c: Context): Long = sp(c).getLong("pendingPhotoTs", 0L)
    fun pendingFailCount(c: Context): Int = sp(c).getInt("pendingFailCount", 0)
    fun setPendingPhotoTs(c: Context, ts: Long) = sp(c).edit().putLong("pendingPhotoTs", ts).apply()
    fun setPendingFailCount(c: Context, n: Int) = sp(c).edit().putInt("pendingFailCount", n).apply()
    fun clearPendingOwnerAlert(c: Context) = sp(c).edit().remove("pendingPhotoTs").remove("pendingFailCount").apply()

    fun alarmEnabled(c: Context) = sp(c).getBoolean("alarm", false)
    fun setAlarmEnabled(c: Context, v: Boolean) = sp(c).edit().putBoolean("alarm", v).apply()
    fun setAlarmResult(c: Context, ok: Boolean, reason: String = "") =
        sp(c).edit().putString("alarmRes", if (ok) "ok" else "fail:$reason").putLong("alarmResAt", System.currentTimeMillis()).apply()
    /** The last few steps of the alarm path, shown under "Alarm status" so a silent alarm shows where it stopped. */
    fun alarmLog(c: Context, line: String) {
        val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val kept = (alarmLogLines(c) + "$t $line").takeLast(16)
        sp(c).edit().putString("alarmLog", kept.joinToString("\n")).commit()
    }
    fun alarmLogLines(c: Context): List<String> = (sp(c).getString("alarmLog", "") ?: "").split("\n").filter { it.isNotBlank() }
    fun alarmResult(c: Context): Pair<String, Long>? = sp(c).getString("alarmRes", null)?.let { it to sp(c).getLong("alarmResAt", 0) }
    fun alarmSound(c: Context): String = AlarmSounds.known(sp(c).getString("alarmSound", null))
        ?: AlarmSounds.suggested(Country.of(c), Locales.wrap(c).resources.configuration.locales[0].language)

    /** The country chosen on the Stolen! tab, or "" to detect it. */
    fun country(c: Context): String { countryChanges; return sp(c).getString("country", "") ?: "" }
    fun setCountry(c: Context, code: String) { sp(c).edit().putString("country", code).apply(); countryChanges++ }
    /** Read by [country], so a screen that shows something for the country is drawn again when it changes. */
    private var countryChanges by androidx.compose.runtime.mutableIntStateOf(0)
    fun setAlarmSound(c: Context, id: String) = sp(c).edit().putString("alarmSound", id).apply()
    fun setLastFail(c: Context, count: Int) = sp(c).edit().putInt("lastFailN", count).putLong("lastFailAt", System.currentTimeMillis()).apply()
    fun lastFail(c: Context): Pair<Int, Long>? = sp(c).getLong("lastFailAt", 0).takeIf { it > 0 }?.let { sp(c).getInt("lastFailN", 0) to it }
    fun alarmFails(c: Context) = sp(c).getInt("alarmFails", 0)
    fun setAlarmFails(c: Context, v: Int) = sp(c).edit().putInt("alarmFails", v).apply()
    fun alarmThreshold(c: Context) = sp(c).getInt("alarmThreshold", 3).coerceIn(1, 5)
    fun setAlarmThreshold(c: Context, v: Int) = sp(c).edit().putInt("alarmThreshold", v.coerceIn(1, 5)).apply()

    fun threshold(c: Context) = sp(c).getInt("threshold", 2)
    fun setThreshold(c: Context, v: Int) = sp(c).edit().putInt("threshold", v).apply()

    fun fails(c: Context) = sp(c).getInt("fails", 0)
    fun setFails(c: Context, v: Int) = sp(c).edit().putInt("fails", v).apply()
    /** The owner got in (any unlock, or opened Hrez): the next wrong attempt counts as the first. */
    fun resetAttempts(c: Context) = sp(c).edit().putInt("fails", 0).putInt("alarmFails", 0).apply()
    fun onboarded(c: Context) = sp(c).getBoolean("onboarded", false)
    fun setOnboarded(c: Context) = sp(c).edit().putBoolean("onboarded", true).apply()
    /** For phones that cannot report their autostart switch: the owner said it is on. */
    fun autostartConfirmed(c: Context) = sp(c).getBoolean("autostartConfirmed", false)
    fun setAutostartConfirmed(c: Context, v: Boolean) = sp(c).edit().putBoolean("autostartConfirmed", v).apply()

    /** "ok" or "fail:<reason>", plus the time of the attempt. */
    fun setResult(c: Context, ok: Boolean, reason: String = "") =
        sp(c).edit().putString("result", if (ok) "ok" else "fail:$reason").putLong("resultAt", System.currentTimeMillis()).apply()

    fun result(c: Context): Pair<String, Long>? = sp(c).getString("result", null)?.let { it to sp(c).getLong("resultAt", 0) }

    fun setMailResult(c: Context, ok: Boolean, reason: String = "") =
        sp(c).edit().putString("mail", if (ok) "ok" else "fail:$reason").putLong("mailAt", System.currentTimeMillis()).apply()

    fun mailResult(c: Context): Pair<String, Long>? = sp(c).getString("mail", null)?.let { it to sp(c).getLong("mailAt", 0) }

    class LastBackup(val mark: String, val away: Boolean, val at: Long)
    /** The last vault backup: the vault's [VaultBackup.mark] at that moment, and whether the file is somewhere other than this phone. */
    fun setBackup(c: Context, mark: String, away: Boolean) =
        sp(c).edit().putString("backupMark", mark).putBoolean("backupAway", away).putLong("backupAt", System.currentTimeMillis()).apply()
    fun backup(c: Context): LastBackup? =
        sp(c).getString("backupMark", null)?.let { LastBackup(it, sp(c).getBoolean("backupAway", false), sp(c).getLong("backupAt", 0)) }

    fun ticks(c: Context, key: String): Set<Int> =
        sp(c).getString(key, "")!!.split(",").mapNotNull { it.toIntOrNull() }.toSet()

    fun setTick(c: Context, key: String, i: Int, on: Boolean) {
        val s = ticks(c, key).let { if (on) it + i else it - i }
        sp(c).edit().putString(key, s.joinToString(",")).apply()
    }

    fun clear(c: Context) = sp(c).edit().clear().apply()
}

object Locales {
    /** The languages of the app, each with the name its speakers use. Every one needs its own values-xx folder and a line in build.gradle.kts. */
    val all = listOf(
        "ar" to "العربية", "en" to "English", "fr" to "Français", "es" to "Español", "pt" to "Português", "de" to "Deutsch", "it" to "Italiano",
        "tr" to "Türkçe", "ur" to "اردو", "hi" to "हिन्दी", "bn" to "বাংলা", "fil" to "Filipino", "id" to "Indonesia",
        "zh" to "中文", "ru" to "Русский", "ja" to "日本語", "ko" to "한국어", "vi" to "Tiếng Việt", "fa" to "فارسی", "th" to "ไทย", "pl" to "Polski",
        "nl" to "Nederlands", "sw" to "Kiswahili",
    )

    /** The same choice as a configuration holding only the language, for the activity. Null = follow the system. */
    fun override(base: Context): Configuration? {
        val loc = Locale(Prefs.lang(base) ?: return null)
        Locale.setDefault(loc)
        return Configuration().apply { fontScale = 0f; setLocale(loc); setLayoutDirection(loc) }  // 0 = keep the phone's text size
    }

    /** Applies the language chosen in the app (null = follow the system), including right-to-left for Arabic, Urdu and Persian. */
    fun wrap(base: Context): Context {
        val l = Prefs.lang(base) ?: return base
        val loc = Locale(l)
        Locale.setDefault(loc)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(loc)
        cfg.setLayoutDirection(loc)
        return base.createConfigurationContext(cfg)
    }
}

object Wipe {
    /** Erases what the user entered and what the app collected. Premium and ad-free time stay, with the install ID they are tied to. */
    fun all(c: Context) {
        Entitlement.load(c)
        val installId = Prefs.installId(c)
        val saf = Prefs.safFolderUri(c)
        if (saf.isNotBlank()) runCatching {
            c.contentResolver.releasePersistableUriPermission(
                Uri.parse(saf),
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
        }
        File(c.filesDir, "vault.enc").delete()
        File(c.filesDir, "vault.enc.bak").delete()
        File(c.filesDir, "mail.enc").delete()
        File(c.filesDir, "mail.enc.bak").delete()
        File(c.filesDir, "telegram.enc").delete()
        File(c.filesDir, "telegram.enc.bak").delete()
        File(c.filesDir, "alarm_custom").delete()
        File(c.filesDir, "proof").deleteRecursively()
        File(c.filesDir, "intruders").deleteRecursively()
        c.cacheDir.deleteRecursively()
        Prefs.clear(c)
        dz.hrez.app.catcher.ExpiryReminder.cancel(c)
        dz.hrez.app.catcher.FoundNotice.clear(c)
        Prefs.setInstallId(c, installId)
        // Keep the existing Keystore key if ent.enc is unreadable or still holds paid time/nonces so a crash cannot strand it.
        val s = Entitlement.state
        val hasEntitlement = s.premiumUntil > 0L || s.adFreeUntil > 0L || s.subActive || s.usedNonces.isNotEmpty()
        if (!Entitlement.unreadable && !hasEntitlement) {
            Crypto.deleteKey()
            Entitlement.rewrite(c)
        }
    }
}
