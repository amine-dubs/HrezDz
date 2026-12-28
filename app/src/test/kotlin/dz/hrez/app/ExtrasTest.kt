package dz.hrez.app

import dz.hrez.app.catcher.SimCheck
import dz.hrez.app.data.SafExport
import dz.hrez.app.data.TelegramValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasTest {
    @Test fun telegramValidatorAcceptsValidAndRejectsBad() {
        assertTrue(TelegramValidator.valid("123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw", "987654321"))
        assertTrue(TelegramValidator.valid("123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw", "-1001234567890"))
        assertFalse(TelegramValidator.valid("bad-token", "987654321"))
        assertFalse(TelegramValidator.valid("123456789:AAHdqTcvCH1vGWJxfSeofSAs0K5PALDsaw", "abc"))
    }

    @Test fun simCheckHashesDeterministicallyAndDetectsChanges() {
        val a = SimCheck.hashIds(listOf(1 to 20, 0 to 10))
        val b = SimCheck.hashIds(listOf(0 to 10, 1 to 20))
        val c = SimCheck.hashIds(listOf(0 to 10))
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertEquals("", SimCheck.hashIds(emptyList()))
        assertFalse(SimCheck.changed("", a))
        assertFalse(SimCheck.changed(a, b))
        assertTrue(SimCheck.changed(a, c))
        assertTrue(SimCheck.changed(a, ""))
    }

    @Test fun safFileNameDistinguishesLens() {
        assertTrue(SafExport.fileName(1_800_000_000_000L, "front").startsWith("Hrez-front-"))
        assertTrue(SafExport.fileName(1_800_000_000_000L, "back").startsWith("Hrez-back-"))
        assertTrue(SafExport.fileName(1_800_000_000_000L, "front").endsWith(".jpg"))
    }
}
