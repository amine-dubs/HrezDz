package dz.hrez.app.catcher

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.annotation.RawRes
import androidx.annotation.StringRes
import dz.hrez.app.R
import java.io.File

/** The sounds a user can pick for the thief alarm. Each built-in clip is a siren around a shouted word. */
object AlarmSounds {
    const val CUSTOM = "custom"
    data class Sound(val id: String, @StringRes val label: Int, @RawRes val raw: Int)

    val builtIn = listOf(
        Sound("ar_thief", R.string.snd_ar_thief, R.raw.alarm_ar_thief),
        Sound("ar_sarraq", R.string.snd_ar_sarraq, R.raw.alarm_ar_sarraq),
        Sound("ar_haramy", R.string.snd_ar_haramy, R.raw.alarm_ar_haramy),
        Sound("ar_f", R.string.snd_ar_f, R.raw.alarm_ar_f),
        Sound("fr", R.string.snd_fr, R.raw.alarm_fr),
        Sound("en", R.string.snd_en, R.raw.alarm_en),
        Sound("siren", R.string.snd_siren, R.raw.alarm_siren),
        // Made by tools/make-sirens.py.
        Sound("yelp", R.string.snd_yelp, R.raw.alarm_yelp),
        Sound("hilo", R.string.snd_hilo, R.raw.alarm_hilo),
        Sound("beeps", R.string.snd_beeps, R.raw.alarm_beeps),
    )

    fun customFile(c: Context) = File(c.filesDir, "alarm_custom")
    fun hasCustom(c: Context) = customFile(c).let { it.exists() && it.length() > 0 }
    fun raw(id: String): Int = builtIn.firstOrNull { it.id == id }?.raw ?: R.raw.alarm_ar_thief

    private const val MAX_BYTES = 4L * 1024 * 1024
    private const val MAX_MS = 60_000

    /** Copies the chosen audio into private storage and checks that it plays. Returns false (and keeps nothing) if not. */
    fun importCustom(c: Context, uri: Uri): Boolean {
        val tmp = File(c.filesDir, "alarm_custom.tmp")
        return try {
            c.contentResolver.openInputStream(uri)!!.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024); var total = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        total += n; if (total > MAX_BYTES) error("too big")
                        out.write(buf, 0, n)
                    }
                }
            }
            val mp = MediaPlayer()
            val ms = try { mp.setDataSource(tmp.path); mp.prepare(); mp.duration } finally { mp.release() }
            if (ms !in 300..MAX_MS) error("length")
            tmp.copyTo(customFile(c), overwrite = true)
            true
        } catch (e: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }
}
