package dz.hrez.app

import dz.hrez.app.data.ActivationCode
import dz.hrez.app.data.EntState
import dz.hrez.app.data.Imei
import dz.hrez.app.data.RedeemResult
import dz.hrez.app.data.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class EntitlementTest {
    private val t0 = 1_800_000_000_000L
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val pub = Base64.getEncoder().encodeToString(keys.public.encoded)

    private fun code(id: String, days: Int, nonce: String, tamper: Boolean = false): String {
        val payload = "H1|$id|$days|$nonce".toByteArray()
        val sig = Signature.getInstance("SHA256withECDSA").apply { initSign(keys.private); update(payload) }.sign()
        val u = Base64.getUrlEncoder().withoutPadding()
        return u.encodeToString(if (tamper) "H1|$id|3650|$nonce".toByteArray() else payload) + "." + u.encodeToString(sig)
    }

    @Test fun threeAdsUnlockSevenDays() {
        var s = EntState()
        s = Rules.onAdWatched(s, t0); assertFalse(Rules.isPremium(s, t0))
        s = Rules.onAdWatched(s, t0); assertFalse(Rules.isPremium(s, t0))
        s = Rules.onAdWatched(s, t0)
        assertTrue(Rules.isPremium(s, t0 + 6 * Rules.DAY))
        assertFalse(Rules.isPremium(s, t0 + 7 * Rules.DAY + 1))
    }

    @Test fun adsDoNotStackWhileActive() {
        var s = EntState()
        repeat(3) { s = Rules.onAdWatched(s, t0) }
        val until = s.premiumUntil
        repeat(3) { s = Rules.onAdWatched(s, t0 + Rules.DAY) }
        assertEquals(until, s.premiumUntil)
    }

    @Test fun turningTheClockBackLocksPremium() {
        var s = EntState()
        repeat(3) { s = Rules.onAdWatched(s, t0) }
        s = s.copy(lastSeen = t0 + 3 * Rules.DAY)          // app was opened 3 days later
        assertFalse(Rules.isPremium(s, t0 + Rules.DAY))      // clock set back to day 1
        assertTrue(Rules.isPremium(s, t0 + 3 * Rules.DAY))   // real time again
    }

    @Test fun validCodeActivatesAdFreeOnce() {
        val c = code("K7M2P9XQ4R", 30, "abc123")
        val (s, r) = Rules.redeem(EntState(), ActivationCode.verify(c, pub), "K7M2P9XQ4R", t0)
        assertEquals(RedeemResult.OK, r)
        assertTrue(Rules.isAdFree(s, t0 + 29 * Rules.DAY)); assertFalse(Rules.isAdFree(s, t0 + 31 * Rules.DAY))
        assertEquals(RedeemResult.USED, Rules.redeem(s, ActivationCode.verify(c, pub), "K7M2P9XQ4R", t0).second)
    }

    @Test fun codeForAnotherInstallIsRefused() {
        val c = code("K7M2P9XQ4R", 30, "n1")
        assertEquals(RedeemResult.OTHER_DEVICE, Rules.redeem(EntState(), ActivationCode.verify(c, pub), "AAAAAAAAAA", t0).second)
    }

    @Test fun forgedOrEditedCodesAreInvalid() {
        assertNull(ActivationCode.verify(code("K7M2P9XQ4R", 30, "n2", tamper = true), pub))
        assertNull(ActivationCode.verify("garbage", pub))
        val other = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        assertNull(ActivationCode.verify(code("K7M2P9XQ4R", 30, "n3"), Base64.getEncoder().encodeToString(other.public.encoded)))
        assertNotNull(ActivationCode.verify(code("K7M2P9XQ4R", 30, "n4"), pub))
    }

    @Test fun imeiLuhn() {
        assertEquals(Imei.State.OK, Imei.state("490154203237518"))
        assertEquals(Imei.State.BAD, Imei.state("490154203237519"))
        assertEquals(Imei.State.LENGTH, Imei.state("1234"))
    }
}
