package dz.hrez.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dz.hrez.app.R
import dz.hrez.app.data.Backup
import dz.hrez.app.data.Prefs
import dz.hrez.app.data.VaultBackup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

private enum class Ask { NONE, NEW_PASSWORD, OPEN_PASSWORD, SAVED, SENT }

private fun InputStream.readUpTo(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(64 * 1024)
    while (true) {
        val n = read(buf)
        if (n < 0) return out.toByteArray()
        if (out.size() + n > max) throw Backup.NotABackup()
        out.write(buf, 0, n)
    }
}

private fun saveTo(ctx: Context, to: Uri, from: File) {
    val bytes = from.readBytes()
    // "wt" empties an existing file first; some providers only know "w".
    val out = runCatching { ctx.contentResolver.openOutputStream(to, "wt") }.getOrNull()
        ?: ctx.contentResolver.openOutputStream(to, "w") ?: throw IOException()
    out.use { it.write(bytes) }
    // A full disk or a broken provider can lose bytes silently. A cloud app may refuse to read back yet: that is not a failure.
    val back = runCatching { ctx.contentResolver.openInputStream(to)?.use { it.readUpTo(Backup.MAX_FILE) } }.getOrNull()
    if (back != null && !back.contentEquals(bytes)) throw IOException()
}

/** Says whether the vault would survive losing this phone, and makes or opens the backup file. */
@Composable
fun BackupCard(hasPhones: Boolean, onRestored: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    var ask by rememberSaveable { mutableStateOf(Ask.NONE) }
    var path by rememberSaveable { mutableStateOf<String?>(null) }  // the locked copy waiting to be saved or sent
    var mark by rememberSaveable { mutableStateOf("") }
    var openUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var away by rememberSaveable { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val last = remember(rev, hasPhones) { Prefs.backup(ctx) }
    val now = remember(rev, hasPhones) { VaultBackup.mark(ctx) }
    fun toast(id: Int) = Toast.makeText(ctx, id, Toast.LENGTH_LONG).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val file = path?.let(::File)
        if (uri == null || file == null) {
            file?.delete(); path = null
        } else scope.launch {
            busy = true
            val ok = withContext(Dispatchers.IO) {
                runCatching { saveTo(ctx, uri, file) }
                    .onFailure { runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, uri) } }.isSuccess
            }
            busy = false
            if (ok) {
                away = VaultBackup.isAway(uri.authority)
                Prefs.setBackup(ctx, mark, away); rev++; ask = Ask.SAVED
            } else { file.delete(); path = null; toast(R.string.bk_fail) }
        }
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    ctx.contentResolver.openInputStream(uri)!!.use { s -> ByteArray(8).also { DataInputStream(s).readFully(it) } }
                }.getOrNull()?.let(Backup::looksRight) == true
            }
            if (ok) { openUri = uri; wrong = false; ask = Ask.OPEN_PASSWORD } else toast(R.string.bk_not)
        }
    }

    fun make(password: String) {
        ask = Ask.NONE; busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val m = VaultBackup.mark(ctx)
                    val dir = File(ctx.cacheDir, "shots").apply { mkdirs() }
                    dir.listFiles { f -> f.name.endsWith(".hrez") }?.forEach { it.delete() }
                    val f = File(dir, "Hrez-vault-${LocalDate.now()}.hrez")
                    f.writeBytes(Backup.seal(VaultBackup.read(ctx), password))
                    f to m
                }
            }
            busy = false
            res.onSuccess { (f, m) ->
                path = f.path; mark = m
                runCatching { save.launch(f.name) }.onFailure { toast(R.string.dialer_fail) }
            }.onFailure { toast(R.string.bk_fail) }
        }
    }

    fun restore(password: String) {
        val uri = openUri ?: return
        busy = true
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readUpTo(Backup.MAX_FILE) }
                    VaultBackup.restore(ctx, Backup.open(bytes, password))
                }
            }
            busy = false
            res.onSuccess { (phones, photos) ->
                ask = Ask.NONE; openUri = null
                // An empty vault filled from a file kept elsewhere is already backed up there.
                if (!hasPhones && phones > 0) Prefs.setBackup(ctx, VaultBackup.mark(ctx), VaultBackup.isAway(uri.authority))
                rev++; onRestored()
                Toast.makeText(ctx, ctx.getString(R.string.bk_restored, phones, photos), Toast.LENGTH_LONG).show()
            }.onFailure {
                if (it is Backup.WrongPassword) wrong = true
                else { ask = Ask.NONE; openUri = null; toast(if (it is Backup.NotABackup) R.string.bk_not else R.string.bk_fail) }
            }
        }
    }

    /** False if there is nothing to send any more. */
    fun send(): Boolean {
        val f = path?.let(::File)?.takeIf { it.exists() } ?: run { toast(R.string.bk_fail); return false }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        val i = Intent(Intent.ACTION_SEND).setType("application/octet-stream").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = ClipData.newRawUri("", uri)
        ctx.openSafely(Intent.createChooser(i, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        return true
    }

    HrezCard {
        Text(stringResource(R.string.bk_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val safe = last != null && last.mark == now && last.away
        if (!hasPhones) Muted(stringResource(R.string.bk_empty))
        else {
            val day = last?.let { DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it.at)) }.orEmpty()
            Text(
                when {
                    last == null -> stringResource(R.string.bk_none)
                    last.mark != now -> stringResource(R.string.bk_old, day)
                    !last.away -> stringResource(R.string.bk_here)
                    else -> "✓ " + stringResource(R.string.bk_ok, day)
                },
                color = if (safe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasPhones) {
                val label = @Composable { Text(stringResource(R.string.bk_make)) }
                if (safe) OutlinedButton({ ask = Ask.NEW_PASSWORD }, Modifier.weight(1f), enabled = !busy) { label() }
                else Button({ ask = Ask.NEW_PASSWORD }, Modifier.weight(1f), enabled = !busy) { label() }
            }
            OutlinedButton(
                { runCatching { pick.launch(arrayOf("*/*")) }.onFailure { toast(R.string.dialer_fail) } },
                Modifier.weight(1f), enabled = !busy,
            ) { Text(stringResource(R.string.bk_restore)) }
        }
    }

    when (ask) {
        Ask.NONE -> {}
        Ask.NEW_PASSWORD -> PasswordDialog(new = true, wrong = false, busy = false, onCancel = { ask = Ask.NONE }, onOk = ::make)
        Ask.OPEN_PASSWORD -> PasswordDialog(
            new = false, wrong = wrong, busy = busy, onCancel = { ask = Ask.NONE; openUri = null }, onOk = { wrong = false; restore(it) },
        )
        Ask.SAVED -> AlertDialog(
            onDismissRequest = { ask = Ask.NONE },
            title = { Text(stringResource(R.string.bk_saved)) },
            text = { Text(stringResource(if (away) R.string.bk_saved_away else R.string.bk_here)) },
            confirmButton = { TextButton({ ask = if (send() && !away) Ask.SENT else Ask.NONE }) { Text(stringResource(R.string.bk_send)) } },
            dismissButton = { TextButton({ ask = Ask.NONE }) { Text(stringResource(R.string.close)) } },
        )
        // Android does not say whether the other app really sent it.
        Ask.SENT -> AlertDialog(
            onDismissRequest = { ask = Ask.NONE },
            text = { Text(stringResource(R.string.bk_sent_ask)) },
            confirmButton = { TextButton({ Prefs.setBackup(ctx, mark, true); rev++; ask = Ask.NONE }) { Text(stringResource(R.string.bk_sent_yes)) } },
            dismissButton = { TextButton({ ask = Ask.NONE }) { Text(stringResource(R.string.bk_sent_no)) } },
        )
    }
}

@Composable
private fun PasswordDialog(new: Boolean, wrong: Boolean, busy: Boolean, onCancel: () -> Unit, onOk: (String) -> Unit) {
    // Not saved across a restart: a password must not reach the disk.
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val good = if (new) Backup.goodPassword(p1) && p1 == p2 else p1.isNotEmpty()
    val look = if (show) VisualTransformation.None else PasswordVisualTransformation()
    val keys = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text(stringResource(if (new) R.string.bk_pw_new else R.string.bk_pw_open)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (new) Text(stringResource(R.string.bk_pw_warn))
                OutlinedTextField(
                    p1, { p1 = it.take(200) }, label = { Text(stringResource(R.string.bk_pw)) }, singleLine = true, enabled = !busy,
                    visualTransformation = look, keyboardOptions = keys, isError = wrong || (new && p1.isNotEmpty() && !Backup.goodPassword(p1)),
                    supportingText = {
                        if (new) Text(stringResource(R.string.bk_pw_rule, Backup.MIN_PASSWORD))
                        else if (wrong) Text(stringResource(R.string.bk_pw_wrong))
                    },
                )
                if (new) OutlinedTextField(
                    p2, { p2 = it.take(200) }, label = { Text(stringResource(R.string.bk_pw_again)) }, singleLine = true,
                    visualTransformation = look, keyboardOptions = keys, isError = p2.isNotEmpty() && p1 != p2,
                )
                TextButton({ show = !show }) { Text(stringResource(if (show) R.string.bk_pw_hide else R.string.bk_pw_show)) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton({ onOk(p1) }, enabled = good && !busy) { Text(stringResource(if (new) R.string.bk_make else R.string.bk_restore)) } },
        dismissButton = { TextButton(onCancel, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
    )
}
