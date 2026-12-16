package dz.hrez.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dz.hrez.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/**
 * Website APK only: tells the user when the website has a newer version. It reads one small public file, at most once a
 * day and only while Hrez is open, sends nothing about the user or the phone, and never downloads or installs anything.
 */
object Updates {
    const val SITE = "https://amine-dubs.github.io/HrezDz/"
    private const val DAY = 24 * 3600_000L
    private val VERSION = Regex("\\d{1,4}(\\.\\d{1,4}){1,3}")

    /** The newer version on the website, or null. */
    var available by mutableStateOf<String?>(null)
        private set
    var postponed by mutableStateOf(false)
        private set

    private fun sp(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)

    suspend fun check(c: Context, now: Long = System.currentTimeMillis()) {
        show(c, now)
        if (now - sp(c).getLong("checkedAt", 0) in 0 until DAY) return
        val found = withContext(Dispatchers.IO) { runCatching { fetch() }.getOrNull() } ?: return
        sp(c).edit().putString("latest", found).putLong("checkedAt", now).apply()
        show(c, now)
    }

    fun postpone(c: Context, now: Long = System.currentTimeMillis()) {
        sp(c).edit().putLong("postponedAt", now).apply()
        postponed = true
    }

    private fun show(c: Context, now: Long) {
        available = sp(c).getString("latest", null)?.takeIf { newer(it, BuildConfig.VERSION_NAME) }
        postponed = now - sp(c).getLong("postponedAt", 0) in 0 until 7 * DAY
    }

    private fun fetch(): String? {
        val conn = URL(SITE + "version.txt").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            if (conn.responseCode != 200) return null
            val buf = ByteArray(32)
            val n = conn.inputStream.use { it.read(buf) }
            return parse(String(buf, 0, n.coerceAtLeast(0)))
        } finally {
            conn.disconnect()
        }
    }

    /** The version number, or null for anything that is not one (an error page, for example). */
    fun parse(text: String): String? = text.trim().takeIf { VERSION.matches(it) }

    fun newer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
            if (d != 0) return d > 0
        }
        return false
    }
}
