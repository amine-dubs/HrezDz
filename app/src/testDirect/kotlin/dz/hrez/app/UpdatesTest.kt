package dz.hrez.app

import dz.hrez.app.data.Updates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun comparesNumbersNotText() {
        assertTrue(Updates.newer("0.2.1", "0.2.0"))
        assertTrue(Updates.newer("0.10.0", "0.9.9"))
        assertTrue(Updates.newer("1.0", "0.9.9"))
        assertFalse(Updates.newer("0.2.1", "0.2.1"))
        assertFalse(Updates.newer("0.2", "0.2.0"))
        assertFalse(Updates.newer("0.2.0", "0.2.1"))
    }

    @Test fun acceptsOnlyAVersionNumber() {
        assertEquals("0.2.1", Updates.parse("0.2.1\n"))
        assertNull(Updates.parse("<!DOCTYPE html>"))
        assertNull(Updates.parse(""))
        assertNull(Updates.parse("0.2.1 https://example.com"))
    }
}
