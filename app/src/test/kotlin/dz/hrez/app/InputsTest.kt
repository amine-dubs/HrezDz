package dz.hrez.app

import dz.hrez.app.data.Imei
import dz.hrez.app.data.Inputs
import dz.hrez.app.data.Relay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class InputsTest {
    private val today = LocalDate.of(2026, 12, 15)
    private val now = LocalDateTime.of(2026, 12, 15, 10, 0)

    @Test fun impossibleAndFutureDaysAreRefused() {
        listOf("2070-70-99", "2026-02-30", "2025-02-29", "2026-12-16", "1999-12-31", "", "abc", "2026-1-5").forEach { assertNull(it, Inputs.day(it, today)) }
        listOf("2024-02-29", "2026-12-15", "2000-01-01").forEach { assertNotNull(it, Inputs.day(it, today)) }
    }

    @Test fun impossibleAndFutureMomentsAreRefused() {
        listOf("2070-70-99 10:00", "2026-02-30 10:00", "2026-12-14 25:00", "2026-12-14 24:00", "2026-12-14 10:60", "2026-12-15 10:01", "2026-12-14", "")
            .forEach { assertNull(it, Inputs.moment(it, now)) }
        assertEquals(now, Inputs.moment(Inputs.format(now), now))
    }

    @Test fun arabicDigitsWorkInImei() {
        assertEquals("490154203237518", Imei.digits("٤٩٠١٥٤٢٠٣٢٣٧٥١٨"))
        assertEquals(Imei.State.OK, Imei.state("٤٩٠١٥٤٢٠٣٢٣٧٥١٨"))
    }

    @Test fun fakeImeisAreRefused() {
        assertEquals(Imei.State.BAD, Imei.state("000000000000000"))
        assertEquals(Imei.State.BAD, Imei.state("490154203237519"))
        assertEquals(Imei.State.LENGTH, Imei.state("49015420323751"))
    }

    @Test fun referencesKeepOnlyUsefulCharacters() {
        assertEquals("AB-12/3.4 5", Inputs.reference("AB-١٢/3.4 5<>\n😀", 40))
        assertEquals("123", Inputs.reference("12345", 3))
    }

    @Test fun namesNeedLetters() {
        assertTrue(Inputs.hasLetter("أمين")); assertFalse(Inputs.hasLetter("123 !")); assertFalse(Inputs.hasText(" .- "))
    }

    @Test fun malformedEmailsAreRefused() {
        listOf("a@b", "a..b@c.com", ".a@c.com", "a@c..com", "a b@c.com").forEach { assertFalse(it, Relay.EMAIL.matches(it)) }
        assertTrue(Relay.EMAIL.matches("first.last+tag@mail.example.com"))
    }

    @Test fun anImeiKeepsItsOrderInsideArabicText() {
        assertEquals("\u206649 015420 323751 8\u2069", Imei.format("490154203237518"))
        assertEquals("", Imei.format(""))
    }
}
