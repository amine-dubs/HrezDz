package dz.hrez.app

import dz.hrez.app.data.Backup
import dz.hrez.app.data.Phone
import dz.hrez.app.data.VaultBackup
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val a = "11111111-1111-4111-8111-111111111111"
    private val b = "22222222-2222-4222-8222-222222222222"
    private val pw = "blue donkey 7 رمان"
    private val phone = Phone(a, "هاتفي", "490154203237518", "", "SN-1", "2025-01-02", "Shop 😀", 5L)
    private val jpeg = ByteArray(5000) { it.toByte() }
    private fun content(id: String = a, kind: String = "box") =
        Backup.Content(listOf(phone.copy(id = id)), listOf(Backup.Photo(id, kind, 9L, jpeg)))

    @Test fun aBackupOpensWithItsPasswordAndHoldsEverything() {
        val c = Backup.open(Backup.seal(content(), pw), pw)
        assertEquals(listOf(phone), c.phones)
        assertEquals(listOf(a, "box", 9L), c.photos.single().let { listOf(it.phoneId, it.kind, it.ts) })
        assertArrayEquals(jpeg, c.photos.single().jpeg)
    }

    @Test fun aWrongPasswordOrAChangedFileIsRefused() {
        val f = Backup.seal(content(), pw)
        assertThrows(Backup.WrongPassword::class.java) { Backup.open(f, "$pw ") }
        listOf(12, 30, 40, f.size - 1).forEach { i ->  // salt, iv, first and last encrypted byte
            assertThrows(Backup.WrongPassword::class.java) { Backup.open(f.copyOf().also { it[i] = (it[i] + 1).toByte() }, pw) }
        }
    }

    @Test fun nothingReadableIsLeftInTheFile() {
        val text = String(Backup.seal(content(), pw), Charsets.ISO_8859_1)
        listOf("490154203237518", "SN-1", a).forEach { assertFalse(it, it in text) }
    }

    @Test fun otherFilesAreNotBackups() {
        listOf(ByteArray(0), ByteArray(500), "HREZBAK".toByteArray(), Backup.seal(content(), pw).copyOf(45)).forEach {
            assertThrows(Backup.NotABackup::class.java) { Backup.open(it, pw) }
        }
    }

    @Test fun aFileCannotChooseWhereItsPhotosAreWritten() {
        assertThrows(Backup.NotABackup::class.java) { Backup.open(Backup.seal(content(id = "../../x"), pw), pw) }
        assertThrows(Backup.NotABackup::class.java) { Backup.open(Backup.seal(content(kind = "../x"), pw), pw) }
    }

    @Test fun theSamePasswordFromAnotherKeyboardWorks() {
        assertEquals(Backup.normalize("word 123"), Backup.normalize("word ١٢٣"))
        assertEquals(Backup.normalize("café"), Backup.normalize("café"))
    }

    @Test fun weakPasswordsAreRefused() {
        listOf("", "short", "aaaaaaaaaaaa", "123412341234", "0123456789", "٠١٢٣٤٥٦٧٨٩").forEach { assertFalse(it, Backup.goodPassword(it)) }
        assertTrue(Backup.goodPassword(pw))
    }

    @Test fun restoringAddsOnlyWhatIsMissing() {
        assertEquals(1, Backup.merge(emptyList(), content()).phones.size)
        assertTrue(Backup.merge(listOf(phone.copy(name = "edited")), content()).phones.isEmpty())
        // Typed again by hand on the new phone: the photos join the phone that is there.
        val typed = Backup.merge(listOf(phone.copy(id = b)), content())
        assertTrue(typed.phones.isEmpty())
        assertEquals(b, typed.photos.single().phoneId)
    }

    @Test fun onlyKnownCloudsCountAsAwayFromThePhone() {
        assertTrue(VaultBackup.isAway("com.google.android.apps.docs.storage"))
        listOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents", "unknown", null)
            .forEach { assertFalse(VaultBackup.isAway(it)) }
    }
}
