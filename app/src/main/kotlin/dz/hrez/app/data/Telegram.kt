package dz.hrez.app.data

import android.content.Context
import org.json.JSONObject
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class TelegramConfig(val token: String, val chatId: String)

/** Pure validation rules for Telegram bot credentials, kept Android-free for unit tests. */
object TelegramValidator {
    private val TOKEN = Regex("^\\d{6,12}:[A-Za-z0-9_-]{20,64}$")
    private val CHAT_ID = Regex("^-?\\d{4,20}$")

    fun valid(token: String, chatId: String): Boolean =
        TOKEN.matches(token.trim()) && CHAT_ID.matches(chatId.trim())
}

/** Encrypted local storage for the user's own Telegram bot credentials. Never sent to Hrez's server. */
object TelegramStore {
    private fun file(c: Context) = File(c.filesDir, "telegram.enc")

    fun load(c: Context): TelegramConfig? = runCatching {
        if (!hasAtomicFile(file(c))) return null
        val o = JSONObject(String(Crypto.decrypt(readAtomic(file(c)))))
        TelegramConfig(o.getString("token"), o.getString("chatId"))
    }.getOrNull()

    fun save(c: Context, cfg: TelegramConfig) {
        val json = JSONObject().put("token", cfg.token.trim()).put("chatId", cfg.chatId.trim()).toString()
        writeAtomic(file(c), Crypto.encrypt(json.toByteArray()))
    }

    fun clear(c: Context) {
        file(c).delete()
        File(c.filesDir, "telegram.enc.bak").delete()
    }
}

/** Talks straight to Telegram's Bot API using the user's own bot token. Errors never include the token. */
object Telegram {
    fun sendMessage(cfg: TelegramConfig, text: String) {
        val conn = URL("https://api.telegram.org/bot${cfg.token}/sendMessage").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "application/json")
            val body = JSONObject().put("chat_id", cfg.chatId).put("text", text).toString().toByteArray()
            conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            if (code >= 400) throw IOException("telegram_http_$code")
        } finally {
            conn.disconnect()
        }
    }

    fun sendPhoto(cfg: TelegramConfig, jpeg: ByteArray, caption: String) {
        val boundary = "----Hrez${System.nanoTime()}"
        val conn = URL("https://api.telegram.org/bot${cfg.token}/sendPhoto").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 40_000
            conn.doOutput = true
            conn.setRequestProperty("content-type", "multipart/form-data; boundary=$boundary")
            DataOutputStream(conn.outputStream).use { out ->
                fun field(name: String, value: String) {
                    out.writeBytes("--$boundary\r\n")
                    out.writeBytes("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    out.write(value.toByteArray(Charsets.UTF_8))
                    out.writeBytes("\r\n")
                }
                field("chat_id", cfg.chatId)
                if (caption.isNotBlank()) field("caption", caption.take(1000))
                out.writeBytes("--$boundary\r\n")
                out.writeBytes("Content-Disposition: form-data; name=\"photo\"; filename=\"intruder.jpg\"\r\n")
                out.writeBytes("Content-Type: image/jpeg\r\n\r\n")
                out.write(jpeg)
                out.writeBytes("\r\n--$boundary--\r\n")
            }
            val code = conn.responseCode
            if (code >= 400) throw IOException("telegram_http_$code")
        } finally {
            conn.disconnect()
        }
    }
}
