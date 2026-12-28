package dz.hrez.app.data

import android.content.Context
import android.util.Base64
import dz.hrez.app.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** The user's own email plus the proof (a keyed hash made by the relay) that they confirmed it. Encrypted on the phone. */
data class VerifiedEmail(val email: String, val token: String)

object AlertStore {
    private fun file(c: Context) = File(c.filesDir, "mail.enc")

    fun load(c: Context): VerifiedEmail? = runCatching {
        if (!hasAtomicFile(file(c))) return null
        val o = JSONObject(String(Crypto.decrypt(readAtomic(file(c)))))
        VerifiedEmail(o.getString("email"), o.getString("token"))
    }.getOrNull()

    fun save(c: Context, v: VerifiedEmail) {
        writeAtomic(file(c), Crypto.encrypt(JSONObject().put("email", v.email).put("token", v.token).toString().toByteArray()))
    }

    fun clear(c: Context) {
        file(c).delete()
        File(c.filesDir, "mail.enc.bak").delete()
    }
}

class RelayException(val status: Int, message: String) : IOException(message) {
    /** A 4xx answer (except rate limits) will never succeed on retry; network errors and 5xx will. */
    val permanent get() = status in 400..499 && status != 429
}

/**
 * Talks to the two Supabase edge functions. The server verifies the email, relays the alert and keeps nothing.
 * Only the public project URL and publishable key are in the app.
 */
object Relay {
    val EMAIL = Regex("^(?!\\.)(?!.*\\.\\.)[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    private fun post(fn: String, body: JSONObject): JSONObject {
        val conn = URL("${BuildConfig.SUPABASE_URL}/functions/v1/$fn").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 40_000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            conn.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = conn.responseCode
            val text = (if (status < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (status >= 400) throw RelayException(status, "HTTP $status")
            return runCatching { JSONObject(text) }.getOrDefault(JSONObject())
        } finally {
            conn.disconnect()
        }
    }

    fun requestCode(email: String, installId: String, lang: String) {
        post("verify-email", JSONObject().put("action", "request").put("email", email).put("install_id", installId).put("lang", lang))
    }

    /** Returns the token, or null when the code is wrong or expired. */
    fun verify(email: String, installId: String, code: String): String? = try {
        post("verify-email", JSONObject().put("action", "verify").put("email", email).put("install_id", installId).put("code", code))
            .optString("token").ifEmpty { null }
    } catch (e: RelayException) {
        if (e.status == 403) null else throw e
    }

    fun sendAlert(
        v: VerifiedEmail,
        installId: String,
        lang: String,
        ts: Long,
        lat: Double?,
        lng: Double?,
        jpeg: ByteArray?,
        test: Boolean = false,
        kind: String? = null,
        extraJpeg: ByteArray? = null,
    ) {
        val o = JSONObject().put("email", v.email).put("install_id", installId).put("token", v.token)
            .put("lang", lang).put("ts", ts / 1000).put("test", test)
        if (kind != null) o.put("kind", kind)
        if (lat != null && lng != null) o.put("lat", lat).put("lng", lng)
        if (jpeg != null) o.put("photo_b64", Base64.encodeToString(jpeg, Base64.NO_WRAP))
        if (extraJpeg != null) o.put("extra_photo_b64", Base64.encodeToString(extraJpeg, Base64.NO_WRAP))
        post("send-alert", o)
    }
}
