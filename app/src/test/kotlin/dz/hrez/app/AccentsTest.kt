package dz.hrez.app

import dz.hrez.app.catcher.AlarmSounds
import dz.hrez.app.data.Country
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentsTest {
    @Test fun eachCountryGetsItsOwnAccent() {
        assertEquals("saudi", AlarmSounds.suggested("SA", "ar"))
        assertEquals("emirati", AlarmSounds.suggested("AE", "en"))
        assertEquals("egyptian", AlarmSounds.suggested("EG", "ar"))
        assertEquals("moroccan", AlarmSounds.suggested("MA", "fr"))
    }

    @Test fun elsewhereTheLanguageDecides() {
        assertEquals("fusha", AlarmSounds.suggested("SE", "ar"))
        assertEquals("ur", AlarmSounds.suggested("PK", "en"))
        assertEquals("fr", AlarmSounds.suggested("SE", "fr"))
        assertEquals("en", AlarmSounds.suggested("", "en"))
    }

    @Test fun everySuggestionExists() {
        (Country.police.keys + listOf("SY", "PS", "LY", "")).forEach { assertNotNull(it, AlarmSounds.find(AlarmSounds.suggested(it, "ar"))) }
    }

    @Test fun choicesFromEarlierVersionsStillWork() {
        listOf("ar_thief", "ar_f", "ar_haramy", "ar_sarraq", "fr", "en", "siren", "yelp", "hilo", "beeps").forEach {
            assertNotNull(it, AlarmSounds.find(AlarmSounds.known(it)!!))
        }
        assertEquals(AlarmSounds.CUSTOM, AlarmSounds.known(AlarmSounds.CUSTOM))
        assertNull(AlarmSounds.known("gone"))
        assertNull(AlarmSounds.known(null))
    }

    @Test fun countryCodesAreCleaned() {
        assertEquals("SA", Country.first("", "sa", "FR"))
        assertEquals("", Country.first(null, "", "419"))
        assertEquals("PS", Country.first("il", "ps"))
        assertTrue("IL" !in Country.all && "IL" !in Country.police)
    }

    @Test fun policeNumbersCanBeDialled() {
        assertTrue(Country.police.size > 200)
        Country.police.forEach { (c, n) ->
            assertTrue(c, c in Country.all && n.size in 1..3 && n.all { it.first.matches(Regex("\\d{2,5}")) })
        }
    }

    @Test fun policeNotAmbulance() {
        mapOf("FR" to "17", "CH" to "117", "TH" to "191", "BR" to "190", "DE" to "110", "SA" to "911", "EG" to "122", "PK" to "15", "IN" to "112")
            .forEach { (c, n) -> assertEquals(c, n, Country.police[c]!!.first().first) }
    }

    @Test fun theVoiceFollowsTheCountrysLanguage() {
        mapOf("MX" to "es", "BR" to "pt", "CH" to "de", "SN" to "fr", "IN" to "hi", "MY" to "id", "NG" to "en", "QA" to "kuwaiti", "TD" to "fusha")
            .forEach { (c, v) -> assertEquals(c, v, AlarmSounds.suggested(c, "ar")) }
        assertEquals("es", AlarmSounds.suggested("SE", "es"))
        assertEquals("zh", AlarmSounds.suggested("CN", "en"))
        assertEquals("ru", AlarmSounds.suggested("KZ", "en"))
        mapOf("JP" to "ja", "KR" to "ko", "VN" to "vi", "IR" to "fa", "TH" to "th", "PL" to "pl", "NL" to "nl", "TZ" to "sw")
            .forEach { (c, v) -> assertEquals(c, v, AlarmSounds.suggested(c, "en")) }
        Country.all.forEach { assertNotNull(it, AlarmSounds.find(AlarmSounds.suggested(it, "xx"))) }
    }

    @Test fun arabicAccentsComeFirstOnlyForArabUsers() {
        fun first(country: String, language: String) = AlarmSounds.arabicFirst(language, AlarmSounds.suggested(country, language))
        assertTrue(first("DZ", "fr") && first("AE", "en") && first("GB", "ar"))
        assertTrue(!first("GB", "en") && !first("FR", "fr") && !first("JP", "ja") && !first("", "en"))
    }

    @Test fun countriesAreAlphabeticalAndSearchable() {
        val en = Country.sorted(java.util.Locale.ENGLISH).map { it.second }
        assertTrue(en.size > 235 && en.indexOf("Algeria") < en.indexOf("Brazil") && en.indexOf("Brazil") < en.indexOf("Zambia"))
        assertEquals("emirats", Country.plain(" \u00c9mirats"))
        assertEquals("\u0627\u0644\u0627\u0631\u062f\u0646", Country.plain("\u0627\u0644\u0623\u0631\u062f\u0646"))
    }
}
