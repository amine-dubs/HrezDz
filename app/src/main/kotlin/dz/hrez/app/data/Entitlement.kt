package dz.hrez.app.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/** Owner-issued activation code: `base64url("H1|INSTALLID|days|nonce") . base64url(ECDSA-P256 signature)`. */
object ActivationCode {
    /** Public half of the owner's signing key. The private half stays on the owner's computer (owner-keys/). */
    const val PUBLIC_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEw97wdmwCeycsxloRCcvTPpWXtO09HZ8wumRinI44eVuLuCotcajqLOy/J2IQPNoBTLiz2aNKBfZtTJ8QklouOg=="

    data class Parsed(val installId: String, val days: Int, val nonce: String)

    fun verify(code: String, publicKeyB64: String = PUBLIC_KEY_B64): Parsed? = runCatching {
        val parts = code.filter { !it.isWhitespace() }.split(".")
        if (parts.size != 2) return null
        val dec = Base64.getUrlDecoder()
        val payload = dec.decode(parts[0])
        val sig = dec.decode(parts[1])
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)))
        val v = Signature.getInstance("SHA256withECDSA").apply { initVerify(key); update(payload) }
        if (!v.verify(sig)) return null
        val f = String(payload, Charsets.UTF_8).split("|")
        if (f.size != 4 || f[0] != "H1") return null
        val days = f[2].toIntOrNull() ?: return null
        if (days !in 1..3650 || !Regex("[A-HJ-NP-Z2-9]{10}").matches(f[1])) return null
        Parsed(f[1], days, f[3])
    }.getOrNull()
}

data class EntState(
    val premiumUntil: Long = 0,
    val adFreeUntil: Long = 0,
    val lastSeen: Long = 0,
    val adProgress: Int = 0,
    val usedNonces: Set<String> = emptySet(),
)

enum class RedeemResult { OK, INVALID, OTHER_DEVICE, USED, CLOCK }

/** Pure rules, no Android, so they can be unit-tested. */
object Rules {
    const val DAY = 24L * 3600 * 1000
    const val WEEK = 7 * DAY
    const val ADS_NEEDED = 3
    private const val SKEW = 10L * 60 * 1000

    /** The clock moved back past the last time we saw it: someone is trying to stretch a trial. */
    fun clockTampered(s: EntState, now: Long) = now < s.lastSeen - SKEW

    fun isPremium(s: EntState, now: Long) = !clockTampered(s, now) && maxOf(s.premiumUntil, s.adFreeUntil) > now
    fun isAdFree(s: EntState, now: Long) = !clockTampered(s, now) && s.adFreeUntil > now
    fun premiumUntil(s: EntState) = maxOf(s.premiumUntil, s.adFreeUntil)

    private fun seen(s: EntState, now: Long) = s.copy(lastSeen = maxOf(s.lastSeen, now))

    /** Called when a rewarded ad was fully watched. The third one unlocks 7 days; no stacking while active. */
    fun onAdWatched(s: EntState, now: Long): EntState {
        if (clockTampered(s, now) || isPremium(s, now)) return seen(s, now)
        val p = s.adProgress + 1
        return if (p >= ADS_NEEDED) seen(s.copy(premiumUntil = now + WEEK, adProgress = 0), now) else seen(s.copy(adProgress = p), now)
    }

    fun redeem(s: EntState, parsed: ActivationCode.Parsed?, installId: String, now: Long): Pair<EntState, RedeemResult> {
        if (clockTampered(s, now)) return s to RedeemResult.CLOCK
        if (parsed == null) return s to RedeemResult.INVALID
        if (parsed.installId != installId) return s to RedeemResult.OTHER_DEVICE
        if (parsed.nonce in s.usedNonces) return s to RedeemResult.USED
        val base = maxOf(now, s.adFreeUntil)
        return seen(s.copy(adFreeUntil = base + parsed.days * DAY, usedNonces = s.usedNonces + parsed.nonce), now) to RedeemResult.OK
    }
}

/** Entitlement kept only on this phone, encrypted with the Keystore key. No server, no account. */
object Entitlement {
    var state by mutableStateOf(EntState())
        private set
    private var loaded = false
    private fun file(c: Context) = File(c.filesDir, "ent.enc")

    @Synchronized
    private fun ensure(c: Context) {
        if (loaded) return
        state = runCatching {
            val o = JSONObject(String(Crypto.decrypt(file(c).readBytes())))
            val n = o.optJSONArray("used") ?: JSONArray()
            EntState(
                o.optLong("premiumUntil"), o.optLong("adFreeUntil"), o.optLong("lastSeen"), o.optInt("adProgress"),
                (0 until n.length()).map { n.getString(it) }.toSet(),
            )
        }.getOrDefault(EntState())
        loaded = true
        refreshSeen(c)
    }

    private fun save(c: Context, s: EntState) {
        state = s
        val o = JSONObject().put("premiumUntil", s.premiumUntil).put("adFreeUntil", s.adFreeUntil)
            .put("lastSeen", s.lastSeen).put("adProgress", s.adProgress).put("used", JSONArray(s.usedNonces.toList()))
        file(c).writeBytes(Crypto.encrypt(o.toString().toByteArray()))
    }

    /** Remembers the latest real time so that turning the clock back can be detected. */
    private fun refreshSeen(c: Context, now: Long = System.currentTimeMillis()) {
        val s = state
        if (!Rules.clockTampered(s, now) && now - s.lastSeen > 3600_000) save(c, s.copy(lastSeen = now))
    }

    fun load(c: Context) = ensure(c)
    fun isPremium(c: Context): Boolean { ensure(c); return Rules.isPremium(state, System.currentTimeMillis()) }
    fun isAdFree(c: Context): Boolean { ensure(c); return Rules.isAdFree(state, System.currentTimeMillis()) }
    fun clockTampered(c: Context): Boolean { ensure(c); return Rules.clockTampered(state, System.currentTimeMillis()) }

    fun onAdWatched(c: Context) { ensure(c); save(c, Rules.onAdWatched(state, System.currentTimeMillis())) }

    fun redeem(c: Context, code: String): RedeemResult {
        ensure(c)
        val (s, r) = Rules.redeem(state, ActivationCode.verify(code), Prefs.installId(c), System.currentTimeMillis())
        if (r == RedeemResult.OK) save(c, s)
        return r
    }

    fun rewrite(c: Context) { ensure(c); save(c, state) }
}
