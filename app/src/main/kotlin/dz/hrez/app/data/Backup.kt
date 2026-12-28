package dz.hrez.app.data

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The vault as one file the owner keeps. The vault itself is locked with a key that cannot leave the phone, so this
 * copy is locked with a password instead: AES-256-GCM, key from PBKDF2-HMAC-SHA256.
 *
 * Layout: magic(7) version(1) iterations(4) salt(16) iv(12) ciphertext. The 40 bytes before the ciphertext are authenticated.
 */
object Backup {
    class Photo(val phoneId: String, val kind: String, val ts: Long, val jpeg: ByteArray)
    class Content(val phones: List<Phone>, val photos: List<Photo>)
    class NotABackup : Exception()
    class WrongPassword : Exception()

    const val MIN_PASSWORD = 10
    const val MAX_FILE = 100 * 1024 * 1024
    private const val HEADER = 40
    private const val ITERATIONS = 600_000
    private val MAGIC = "HREZBAK".toByteArray()
    private const val VERSION: Byte = 1
    private val KINDS = setOf("box", "invoice", "serial", "other")

    fun looksRight(start: ByteArray) =
        start.size > MAGIC.size && start.copyOf(MAGIC.size).contentEquals(MAGIC) && start[MAGIC.size] == VERSION

    /** The same password gives the same key whichever keyboard typed it: accents composed, Arabic digits as 0-9. */
    fun normalize(password: String): String =
        Normalizer.normalize(password, Normalizer.Form.NFKC)
            .map { c -> Character.digit(c, 10).let { d -> if (c.isDigit() && d >= 0) '0' + d else c } }.joinToString("")

    /** A thief who finds the file can try passwords for as long as they like, so short, repeated or digits-only ones are refused. */
    fun goodPassword(p: String) = normalize(p).let { n -> n.length >= MIN_PASSWORD && n.toSet().size >= 5 && n.any { !it.isDigit() } }

    private fun key(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(normalize(password).toCharArray(), salt, iterations, 256)
        return try {
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded, "AES")
        } finally { spec.clearPassword() }
    }

    fun seal(content: Content, password: String): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val head = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).run { write(MAGIC); writeByte(VERSION.toInt()); writeInt(ITERATIONS); write(salt); write(iv) }
        }.toByteArray()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt, ITERATIONS), GCMParameterSpec(128, iv))
        c.updateAAD(head)
        return head + c.doFinal(pack(content))
    }

    fun open(file: ByteArray, password: String): Content {
        if (!looksRight(file) || file.size < HEADER + 16) throw NotABackup()
        val d = DataInputStream(ByteArrayInputStream(file, MAGIC.size + 1, HEADER))
        val iterations = d.readInt()
        if (iterations !in 100_000..5_000_000) throw NotABackup()
        val salt = ByteArray(16).also { d.readFully(it) }
        val iv = ByteArray(12).also { d.readFully(it) }
        val plain = try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(password, salt, iterations), GCMParameterSpec(128, iv))
            c.updateAAD(file.copyOf(HEADER))
            c.doFinal(file, HEADER, file.size - HEADER)
        } catch (e: GeneralSecurityException) { throw WrongPassword() }
        return try { unpack(plain) } catch (e: Exception) { throw NotABackup() }
    }

    private fun pack(c: Content): ByteArray = ByteArrayOutputStream().also { b ->
        DataOutputStream(b).run {
            writeInt(c.phones.size)
            c.phones.forEach { p ->
                listOf(p.id, p.name, p.imei1, p.imei2, p.serial, p.purchase, p.note).forEach { writeUTF(it) }
                writeLong(p.created)
            }
            writeInt(c.photos.size)
            c.photos.forEach { writeUTF(it.phoneId); writeUTF(it.kind); writeLong(it.ts); writeInt(it.jpeg.size); write(it.jpeg) }
        }
    }.toByteArray()

    /** Strict, because ids and kinds become file names and anyone can make a file and hand over its password. */
    private fun unpack(plain: ByteArray): Content {
        val d = DataInputStream(ByteArrayInputStream(plain))
        fun id() = d.readUTF().also { require(UUID.fromString(it).toString() == it) }
        val phones = List(d.readInt().also { require(it in 0..1000) }) {
            Phone(
                id(), d.readUTF().take(60), Imei.digits(d.readUTF()).take(15), Imei.digits(d.readUTF()).take(15),
                d.readUTF().take(40), d.readUTF().take(10), d.readUTF().take(120), d.readLong(),
            )
        }
        val photos = List(d.readInt().also { require(it in 0..10_000) }) {
            val phone = id()
            val kind = d.readUTF().also { require(it in KINDS) }
            val ts = d.readLong()
            val size = d.readInt().also { require(it in 0..d.available()) }
            Photo(phone, kind, ts, ByteArray(size).also { d.readFully(it) })
        }
        return Content(phones, photos)
    }

    /** What a restore adds. Phones already here stay as they are; a phone with the same IMEI counts as the same phone. */
    fun merge(here: List<Phone>, file: Content): Content {
        val ids = HashMap<String, String>()
        val added = ArrayList<Phone>()
        file.phones.forEach { p ->
            val same = (here + added).firstOrNull { it.id == p.id || (p.imei1.isNotEmpty() && p.imei1 in listOf(it.imei1, it.imei2)) }
            ids[p.id] = same?.id ?: p.id
            if (same == null) added += p
        }
        return Content(added, file.photos.mapNotNull { f -> ids[f.phoneId]?.let { Photo(it, f.kind, f.ts, f.jpeg) } })
    }
}

/** Connects [Backup] to the files on this phone. */
object VaultBackup {
    /** Changes whenever the vault does. A hash of encrypted bytes and file names, so it says nothing about the content. */
    fun mark(c: Context): String {
        val md = MessageDigest.getInstance("SHA-256")
        val vf = File(c.filesDir, "vault.enc")
        if (hasAtomicFile(vf)) runCatching { readAtomic(vf) }.getOrNull()?.let { md.update(it) }
        File(c.filesDir, "proof").list().orEmpty().sorted().forEach { md.update(it.toByteArray()) }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun read(c: Context): Backup.Content {
        val store = ProofStore(c)
        val phones = when (val r = VaultStore(c).read()) {
            is VaultRead.Ok -> r.phones
            VaultRead.Unreadable -> throw IOException("vault unreadable")
        }
        return Backup.Content(phones, phones.flatMap { p -> store.list(p.id).map { Backup.Photo(p.id, it.kind, it.ts, store.read(it)) } })
    }

    /** Returns how many phones and photos were added. */
    fun restore(c: Context, file: Backup.Content): Pair<Int, Int> {
        val store = ProofStore(c)
        val vault = VaultStore(c)
        val current = (vault.read() as? VaultRead.Ok)?.phones ?: throw IOException("vault unreadable")
        val new = Backup.merge(current, file)
        if (new.phones.isNotEmpty() && !vault.addAll(new.phones)) throw IOException("vault unreadable")
        return new.phones.size to new.photos.count { store.add(it.phoneId, it.kind, it.jpeg, it.ts) }
    }

    /** Places known to be off this phone. Anything else is treated as on it, the safe guess for a stolen phone. */
    fun isAway(authority: String?) = AWAY.any { authority.orEmpty().startsWith(it) }
    private val AWAY = listOf(
        "com.google.android.apps.docs", "com.microsoft.skydrive", "com.dropbox.", "com.box.android",
        "mega.privacy.android", "com.nextcloud.", "com.owncloud.", "me.proton.android.drive",
    )
}
