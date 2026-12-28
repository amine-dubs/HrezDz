package dz.hrez.app

import dz.hrez.app.catcher.ExpirySchedule
import dz.hrez.app.data.Rules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExpiryTest {
    private val now = 1_800_000_000_000L

    @Test fun sevenDaysSchedulesWarningAndEnd() {
        val p = ExpirySchedule.compute(now + 7 * Rules.DAY, now, enabled = true, clockTampered = false)
        assertEquals(6 * Rules.DAY, p.warnDelayMs)
        assertEquals(7 * Rules.DAY, p.endDelayMs)
    }

    @Test fun lessThanOneDaySchedulesEndOnly() {
        val p = ExpirySchedule.compute(now + 12 * 3600_000L, now, enabled = true, clockTampered = false)
        assertNull(p.warnDelayMs)
        assertEquals(12 * 3600_000L, p.endDelayMs)
    }

    @Test fun disabledOrExpiredOrTamperedCancelsBoth() {
        val none = ExpirySchedule.Plan(null, null)
        assertEquals(none, ExpirySchedule.compute(now + 7 * Rules.DAY, now, enabled = false, clockTampered = false))
        assertEquals(none, ExpirySchedule.compute(now - 1, now, enabled = true, clockTampered = false))
        assertEquals(none, ExpirySchedule.compute(now + 7 * Rules.DAY, now, enabled = true, clockTampered = true))
    }

    @Test fun activeSubscriptionSchedulesFallbackAtThirtyFiveDays() {
        val p = ExpirySchedule.compute(0L, now, enabled = true, clockTampered = false, subExpiresAt = now + Rules.SUB_TTL)
        assertEquals(34 * Rules.DAY, p.warnDelayMs)
        assertEquals(35 * Rules.DAY, p.endDelayMs)
    }
}
