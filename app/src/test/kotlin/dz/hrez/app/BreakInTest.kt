package dz.hrez.app

import dz.hrez.app.catcher.BreakInRule
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BreakInTest {
    private val now = 1_800_000_000_000L

    @Test fun capturesWithinWindowWhenEnabled() {
        assertTrue(BreakInRule.shouldCapture(now - 30_000L, now, breakInOn = true, captureOn = true, premium = true))
        assertTrue(BreakInRule.shouldCapture(now - BreakInRule.WINDOW_MS, now, breakInOn = true, captureOn = true, premium = true))
    }

    @Test fun skipsOutsideWindowOrWhenDisabledOrConsumed() {
        assertFalse(BreakInRule.shouldCapture(0L, now, breakInOn = true, captureOn = true, premium = true))
        assertFalse(BreakInRule.shouldCapture(now - BreakInRule.WINDOW_MS - 1L, now, breakInOn = true, captureOn = true, premium = true))
        assertFalse(BreakInRule.shouldCapture(now + 10_000L, now, breakInOn = true, captureOn = true, premium = true))
        assertFalse(BreakInRule.shouldCapture(now - 5_000L, now, breakInOn = false, captureOn = true, premium = true))
        assertFalse(BreakInRule.shouldCapture(now - 5_000L, now, breakInOn = true, captureOn = false, premium = true))
        assertFalse(BreakInRule.shouldCapture(now - 5_000L, now, breakInOn = true, captureOn = true, premium = false))
    }
}
