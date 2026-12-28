package dz.hrez.app

import dz.hrez.app.data.Locales
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every language must have every text, with the same placeholders, or the app shows English or crashes. */
class LanguagesTest {
    private fun texts(file: File) = Regex("<string name=\"(\\w+)\"([^>]*)>(.*?)</string>", RegexOption.DOT_MATCHES_ALL).findAll(file.readText())
        .filter { "translatable=\"false\"" !in it.groupValues[2] }.associate { it.groupValues[1] to it.groupValues[3] }

    private fun placeholders(s: String) = Regex("%\\d\\$[sd]").findAll(s).map { it.value }.sorted().toList()

    @Test fun everyLanguageIsComplete() {
        for (flavor in listOf("main", "direct", "play")) {
            val res = File("src/$flavor/res")
            val english = texts(File(res, "values/strings.xml"))
            assertTrue(flavor, english.size >= if (flavor == "main") 10 else 5)
            Locales.all.map { it.first }.filter { it != "en" }.forEach { code ->
                val other = texts(File(res, "values-${if (code == "id") "in" else code}/strings.xml"))
                assertEquals("$flavor $code", english.keys, other.keys)
                english.forEach { (k, v) ->
                    assertTrue("$flavor $code $k is empty", other.getValue(k).isNotBlank())
                    assertEquals("$flavor $code $k", placeholders(v), placeholders(other.getValue(k)))
                }
            }
        }
    }
}
