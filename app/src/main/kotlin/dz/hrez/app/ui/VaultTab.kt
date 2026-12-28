package dz.hrez.app.ui

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import dz.hrez.app.R
import dz.hrez.app.data.Entitlement
import dz.hrez.app.data.Images
import dz.hrez.app.data.Imei
import dz.hrez.app.data.Inputs
import dz.hrez.app.data.Intruder
import dz.hrez.app.data.IntruderStore
import dz.hrez.app.data.Phone
import dz.hrez.app.data.Proof
import dz.hrez.app.data.ProofStore
import dz.hrez.app.data.VaultRead
import dz.hrez.app.data.VaultStore
import dz.hrez.app.data.ltr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.DateFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID

private sealed interface V {
    data object List : V
    data class Form(val id: String?) : V
    data class Detail(val id: String) : V
    data class Decl(val id: String) : V
}

/** Saves the open screen, so it survives rotation and the trip to the camera app. */
private val ScreenSaver = Saver<V, String>(
    save = {
        when (it) {
            V.List -> "list"
            is V.Form -> "form:${it.id.orEmpty()}"
            is V.Detail -> "detail:${it.id}"
            is V.Decl -> "decl:${it.id}"
        }
    },
    restore = {
        val id = it.substringAfter(':', "")
        when (it.substringBefore(':')) {
            "form" -> V.Form(id.ifEmpty { null })
            "detail" -> V.Detail(id)
            "decl" -> V.Decl(id)
            else -> V.List
        }
    },
)

@Composable
fun VaultTab(onGoCatch: () -> Unit = {}) {
    val ctx = LocalContext.current
    val store = remember { VaultStore(ctx) }
    var rev by remember { mutableIntStateOf(0) }
    val read = remember(rev) { store.read() }
    val unreadable = read is VaultRead.Unreadable
    val phones = (read as? VaultRead.Ok)?.phones.orEmpty()
    var screen by rememberSaveable(stateSaver = ScreenSaver) { mutableStateOf<V>(V.List) }
    val scroll = key(screen) { rememberScrollState() }  // each screen opens at its top
    // System Back steps back inside the vault instead of leaving the app.
    androidx.activity.compose.BackHandler(enabled = screen != V.List) {
        screen = when (val s = screen) {
            is V.Decl -> V.Detail(s.id)
            is V.Form -> if (s.id != null) V.Detail(s.id) else V.List
            else -> V.List
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (val s = screen) {
            V.List -> VaultList(
                phones, unreadable = unreadable, onRetry = { rev++ }, onRestored = { rev++ },
                onAdd = { screen = V.Form(null) }, onOpen = { screen = V.Detail(it) }, onGoCatch = onGoCatch,
            )
            is V.Form -> PhoneForm(
                phones.firstOrNull { it.id == s.id },
                otherImeis = phones.filter { it.id != s.id }.flatMap { listOf(it.imei1, it.imei2) }.filter { it.isNotEmpty() },
                onSave = {
                    if (store.upsert(it)) { rev++; screen = V.Detail(it.id) }
                    else { Toast.makeText(ctx, R.string.vault_unreadable, Toast.LENGTH_LONG).show(); rev++ }
                },
                onCancel = { screen = if (s.id != null) V.Detail(s.id) else V.List },
            )
            is V.Detail -> {
                val p = phones.firstOrNull { it.id == s.id }
                if (p == null) screen = V.List else PhoneDetail(
                    p, onBack = { screen = V.List }, onEdit = { screen = V.Form(p.id) },
                    onDelete = {
                        if (store.delete(p.id)) { rev++; screen = V.List }
                        else { Toast.makeText(ctx, R.string.vault_unreadable, Toast.LENGTH_LONG).show(); rev++ }
                    },
                    onDecl = { screen = V.Decl(p.id) },
                )
            }
            is V.Decl -> {
                val p = phones.firstOrNull { it.id == s.id }
                if (p == null) screen = V.List else Declaration(p, scroll = scroll, onBack = { screen = V.Detail(p.id) })
            }
        }
    }
}

@Composable
private fun VaultList(phones: List<Phone>, unreadable: Boolean, onRetry: () -> Unit, onRestored: () -> Unit, onAdd: () -> Unit, onOpen: (String) -> Unit, onGoCatch: () -> Unit) {
    val ctx = LocalContext.current
    TitleWithHelp(stringResource(R.string.vault_title), HelpTopic.VAULT)
    UpdateCard(canPostpone = true)
    if (unreadable) {
        HrezCard {
            Text(stringResource(R.string.vault_unreadable), color = MaterialTheme.colorScheme.error)
            OutlinedButton(onClick = onRetry, Modifier.fillMaxWidth()) { Text(stringResource(R.string.retry)) }
        }
    }
    Button(onClick = onAdd, Modifier.fillMaxWidth(), enabled = !unreadable) {
        Icon(Icons.Filled.Add, null); Text("  " + stringResource(R.string.add_phone))
    }
    if (!unreadable && phones.isEmpty()) {
        HrezCard {
            Muted(stringResource(R.string.empty_vault))
            TextButton(onClick = onGoCatch) { Text(stringResource(R.string.vault_setup_catch)) }
        }
    }
    phones.forEach { p ->
        HrezCard(Modifier.clickable { onOpen(p.id) }) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(Imei.format(p.imei1), style = MaterialTheme.typography.bodyLarge)
            if (Imei.state(p.imei1) == Imei.State.OK) Text("✓ " + stringResource(R.string.imei_ok), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
    }
    BackupCard(phones.isNotEmpty(), onRestored)
    HrezCard {
        Text(stringResource(R.string.imei_help))
        OutlinedButton(onClick = { ctx.dial("*#06#") }) {
            Icon(Icons.Filled.Phone, null); Text("  " + stringResource(R.string.dial_now))
        }
    }
}

@Composable
private fun PhoneForm(existing: Phone?, otherImeis: List<String>, onSave: (Phone) -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    var imei1 by rememberSaveable { mutableStateOf(existing?.imei1 ?: "") }
    var imei2 by rememberSaveable { mutableStateOf(existing?.imei2 ?: "") }
    var serial by rememberSaveable { mutableStateOf(existing?.serial ?: "") }
    var purchase by rememberSaveable { mutableStateOf(existing?.purchase ?: "") }
    var note by rememberSaveable { mutableStateOf(existing?.note ?: "") }

    Title(stringResource(if (existing == null) R.string.add_phone else R.string.edit))
    HrezCard {
        OutlinedTextField(name, { name = it.take(60) }, label = { Text(stringResource(R.string.f_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        ImeiField(imei1, { imei1 = it }, stringResource(R.string.f_imei1))
        ImeiField(imei2, { imei2 = it }, stringResource(R.string.f_imei2))
        OutlinedTextField(serial, { serial = Inputs.reference(it, 40) }, label = { Text(stringResource(R.string.f_serial)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        PickField(
            purchase, stringResource(R.string.f_purchase), isError = purchase.isNotEmpty() && Inputs.day(purchase) == null,
            onClear = { purchase = "" },
        ) { pickDay(ctx, Inputs.day(purchase)) { purchase = it.toString() } }
        OutlinedTextField(note, { note = it.take(120) }, label = { Text(stringResource(R.string.f_note)) }, modifier = Modifier.fillMaxWidth())
        OutlinedButton(onClick = { ctx.dial("*#06#") }) { Icon(Icons.Filled.Phone, null); Text("  " + stringResource(R.string.dial_now)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    when {
                        !Inputs.hasText(name) -> Toast.makeText(ctx, R.string.need_name, Toast.LENGTH_SHORT).show()
                        Imei.state(imei1) != Imei.State.OK || (imei2.isNotEmpty() && Imei.state(imei2) != Imei.State.OK) ->
                            Toast.makeText(ctx, R.string.need_imei, Toast.LENGTH_SHORT).show()
                        imei1 == imei2 -> Toast.makeText(ctx, R.string.imei_same, Toast.LENGTH_SHORT).show()
                        imei1 in otherImeis || imei2 in otherImeis -> Toast.makeText(ctx, R.string.imei_saved, Toast.LENGTH_SHORT).show()
                        purchase.isNotEmpty() && Inputs.day(purchase) == null -> Toast.makeText(ctx, R.string.bad_date, Toast.LENGTH_SHORT).show()
                        else -> onSave(
                            Phone(existing?.id ?: UUID.randomUUID().toString(), name.trim(), imei1, imei2, serial.trim(), purchase.trim(), note.trim(), existing?.created ?: System.currentTimeMillis()),
                        )
                    }
                },
                Modifier.weight(1f),
            ) { Text(stringResource(R.string.save)) }
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
        }
    }
}

private fun pickDay(ctx: Context, start: LocalDate?, onPick: (LocalDate) -> Unit) {
    val s = start ?: LocalDate.now()
    DatePickerDialog(ctx, { _, y, m, d -> onPick(LocalDate.of(y, m + 1, d)) }, s.year, s.monthValue - 1, s.dayOfMonth).apply {
        datePicker.minDate = Inputs.FIRST_DAY.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        datePicker.maxDate = System.currentTimeMillis()
    }.show()
}

/** A field filled from a picker: a typed date can be impossible, a picked one cannot. */
@Composable
private fun PickField(value: String, label: String, isError: Boolean, onClear: () -> Unit, onPick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            OutlinedTextField(
                ltr(value), {}, readOnly = true, label = { Text(label) }, singleLine = true, isError = isError, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { Icon(Icons.Filled.DateRange, null) },
            )
            Box(Modifier.matchParentSize().clickable(role = Role.Button, onClick = onPick).semantics { contentDescription = "$label $value" })
        }
        if (value.isNotEmpty()) IconButton(onClick = onClear) { Icon(Icons.Filled.Close, stringResource(R.string.del)) }
    }
}

@Composable
private fun ImeiField(value: String, onChange: (String) -> Unit, label: String) {
    val st = Imei.state(value)
    OutlinedTextField(
        value = value, onValueChange = { onChange(Imei.digits(it).take(15)) },
        label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        isError = st == Imei.State.BAD,
        supportingText = {
            when (st) {
                Imei.State.OK -> Text("✓ " + stringResource(R.string.imei_ok), color = MaterialTheme.colorScheme.primary)
                Imei.State.BAD -> Text(stringResource(R.string.imei_bad))
                Imei.State.LENGTH -> Text(stringResource(R.string.imei_len))
                Imei.State.EMPTY -> {}
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneDetail(p: Phone, onBack: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit, onDecl: () -> Unit) {
    val ctx = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
    HrezCard {
        Title(p.name)
        Field(stringResource(R.string.f_imei1), Imei.format(p.imei1))
        if (p.imei2.isNotEmpty()) Field(stringResource(R.string.f_imei2), Imei.format(p.imei2))
        if (p.serial.isNotEmpty()) Field(stringResource(R.string.f_serial), ltr(p.serial))
        if (p.purchase.isNotEmpty()) Field(stringResource(R.string.f_purchase), ltr(p.purchase))
        if (p.note.isNotEmpty()) Field(stringResource(R.string.f_note), p.note)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { ctx.copyText(listOf(p.imei1, p.imei2).filter { it.isNotEmpty() }.joinToString("\n")) }) { Text(stringResource(R.string.copy_all)) }
            TextButton(onClick = onEdit) { Text(stringResource(R.string.edit)) }
            TextButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.del), color = MaterialTheme.colorScheme.error) }
        }
    }
    ProofSection(p.id)
    OutlinedButton(onClick = onDecl, Modifier.fillMaxWidth()) { Text(stringResource(R.string.declaration)) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.del_confirm)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(stringResource(R.string.del), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun Field(label: String, value: String) {
    Column {
        Muted(label)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProofSection(phoneId: String) {
    val ctx = LocalContext.current
    val store = remember { ProofStore(ctx) }
    val scope = rememberCoroutineScope()
    var rev by remember { mutableIntStateOf(0) }
    val proofs = remember(rev) { store.list(phoneId) }
    var kind by rememberSaveable { mutableStateOf("box") }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }  // path of the temporary camera file
    val kinds = listOf("box" to R.string.k_box, "invoice" to R.string.k_invoice, "serial" to R.string.k_serial, "other" to R.string.k_other)

    fun ingest(uri: Uri) {
        scope.launch {
            val bytes = withContext(Dispatchers.IO) { runCatching { Images.compress(ctx, uri) }.getOrNull() }
            if (bytes == null) Toast.makeText(ctx, R.string.photo_fail, Toast.LENGTH_SHORT).show()
            else { withContext(Dispatchers.IO) { store.add(phoneId, kind, bytes) }; rev++ }
            shot?.let { File(it).delete() }; shot = null
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        shot?.let(::File)?.let { f -> if (ok) ingest(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)) else { f.delete(); shot = null } }
    }
    fun launchCamera() {
        val f = File(File(ctx.cacheDir, "shots").apply { mkdirs() }, "p_${System.currentTimeMillis()}.jpg")
        shot = f.path
        camera.launch(FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f))
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) launchCamera() }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { ingest(it) } }

    HrezCard {
        Text(stringResource(R.string.proof), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        proofs.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { pr -> ProofThumb(pr, Modifier.weight(1f), onDelete = { store.delete(pr); rev++ }) }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            kinds.forEach { (k, label) -> FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(stringResource(label)) }) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                    else perm.launch(Manifest.permission.CAMERA)
                },
                Modifier.weight(1f),
            ) { Text(stringResource(R.string.take_photo)) }
            OutlinedButton(onClick = { gallery.launch("image/*") }, Modifier.weight(1f)) { Text(stringResource(R.string.from_gallery)) }
        }
    }
}

@Composable
private fun ProofThumb(p: Proof, modifier: Modifier, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, p.file) {
        value = withContext(Dispatchers.IO) { runCatching { Images.decode(ProofStore(ctx).read(p), sample = 4) }.getOrNull() }
    }
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(10.dp)).then(Modifier)) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        IconButton(onClick = onDelete, Modifier.align(Alignment.TopEnd)) {
            Icon(Icons.Filled.Close, stringResource(R.string.del), tint = androidx.compose.ui.graphics.Color.White)
        }
    }
}

/* ------------------------------------------------------------------ declaration (print or save as PDF) */

private var printHolder: WebView? = null

internal data class ReportEvidence(
    val label: String,
    val timeText: String,
    val locationText: String,
    val mapsUrl: String?,
    val dataUrl: String?,
)

private const val MAX_REPORT_PHOTOS = 4

private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")

internal fun buildDeclarationHtml(
    rtl: Boolean,
    title: String,
    rows: List<Pair<String, String>>,
    body: String,
    signedLine: String,
    signatureLabel: String,
    note: String,
    evidenceTitle: String = "",
    evidence: List<ReportEvidence> = emptyList(),
): String {
    val rowsHtml = rows.filter { it.second.isNotBlank() }
        .joinToString("") { (k, v) -> "<tr><th>${esc(k)}</th><td>${esc(v)}</td></tr>" }
    val evHtml = if (evidence.isEmpty()) "" else buildString {
        append("""<div class="ev"><h2>${esc(evidenceTitle)}</h2>""")
        evidence.forEach { item ->
            append("""<div class="ev-item">""")
            if (item.dataUrl != null && item.dataUrl.startsWith("data:image/jpeg;base64,")) {
                append("""<img src="${esc(item.dataUrl)}" />""")
            }
            append("""<div class="ev-meta"><b>${esc(item.label)}</b><br/>${esc(item.timeText)}""")
            if (item.locationText.isNotBlank()) append("""<br/>${esc(item.locationText)}""")
            if (item.mapsUrl != null && item.mapsUrl.startsWith("https://maps.google.com/")) {
                append("""<br/><a href="${esc(item.mapsUrl)}">${esc(item.mapsUrl)}</a>""")
            }
            append("</div></div>")
        }
        append("</div>")
    }
    return """<html dir="${if (rtl) "rtl" else "ltr"}"><head><meta charset="utf-8"><style>
        body{font:12pt/1.45 serif;padding:6mm} h1{text-align:center;font-size:18pt;margin:0 0 4mm} h2{font-size:13pt;margin-top:5mm;border-bottom:1px solid #bbb;padding-bottom:1mm}
        table{width:100%;border-collapse:collapse} th{text-align:start;width:35%;vertical-align:top;padding:1.5mm 0} td{padding:1.5mm 0}
        .sign{margin-top:9mm;display:flex;justify-content:space-between} .note{margin-top:5mm;font-size:9pt;color:#444}
        .ev{page-break-inside:avoid} .ev-item{display:flex;gap:4mm;align-items:flex-start;margin:3mm 0;page-break-inside:avoid}
        .ev-item img{max-width:52mm;max-height:52mm;border:1px solid #ccc} .ev-meta{font-size:9.5pt;word-break:break-word}</style></head><body>
        <h1>${esc(title)}</h1><table>$rowsHtml</table>
        <p style="margin-top:7mm">${esc(body)}</p>$evHtml
        <div class="sign"><span>${esc(signedLine)}</span><span>${esc(signatureLabel)} : ____________</span></div>
        <p class="note">${esc(note)}</p></body></html>"""
}

private fun encodeEvidencePhoto(ctx: Context, i: Intruder): String? = runCatching {
    val bmp = Images.decodeAtLeast(IntruderStore(ctx).read(i), 900, rotation = i.rotation) ?: return null
    val scale = minOf(1f, 900f / maxOf(bmp.width, bmp.height))
    val small = if (scale < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true) else bmp
    val bytes = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 75, it) }.toByteArray()
    "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(bytes)
}.getOrNull()

private fun printHtml(ctx: Context, html: String) {
    val wv = WebView(ctx).apply {
        settings.javaScriptEnabled = false
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportMultipleWindows(false)
    }
    printHolder = wv
    wv.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean = true
        override fun onPageFinished(view: WebView, url: String?) {
            // Some phones have no print service.
            runCatching {
                val pm = ctx.getSystemService(Context.PRINT_SERVICE) as PrintManager
                pm.print("Hrez-declaration", view.createPrintDocumentAdapter("Hrez-declaration"), PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).build())
            }.onFailure { Toast.makeText(ctx, R.string.print_fail, Toast.LENGTH_LONG).show() }
        }
    }
    wv.loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
}

@Composable
private fun EvidenceThumb(item: Intruder) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, item.ts) {
        value = withContext(Dispatchers.IO) {
            runCatching { Images.decodeAtLeast(IntruderStore(ctx).read(item), 160, rotation = item.rotation) }.getOrNull()
        }
    }
    Box(Modifier.padding(end = 8.dp).size(44.dp).clip(RoundedCornerShape(8.dp))) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
private fun Declaration(p: Phone, scroll: androidx.compose.foundation.ScrollState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val adFree = remember(Entitlement.state) { Entitlement.isAdFree(ctx) }
    val intruders by produceState(emptyList<Intruder>()) {
        value = withContext(Dispatchers.IO) { IntruderStore(ctx).list().take(10) }
    }
    var selectedCsv by rememberSaveable { mutableStateOf("") }
    val selected = remember(selectedCsv) { selectedCsv.split(",").mapNotNull { it.toLongOrNull() }.toSet() }
    var owner by rememberSaveable { mutableStateOf("") }
    var idNo by rememberSaveable { mutableStateOf("") }
    var whenT by rememberSaveable { mutableStateOf("") }
    var whereT by rememberSaveable { mutableStateOf("") }
    var what by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }  // marks the fields still missing after a first Print
    var building by remember { mutableStateOf(false) }
    val ownerOk = Inputs.hasLetter(owner)
    val whenOk = Inputs.moment(whenT) != null
    val whereOk = Inputs.hasText(whereT)

    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
    Title(stringResource(R.string.decl_title))
    Muted(stringResource(R.string.decl_sub))
    HrezCard {
        OutlinedTextField(owner, { owner = it.take(80) }, label = { Text(stringResource(R.string.d_owner)) }, isError = tried && !ownerOk, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(idNo, { idNo = Inputs.reference(it, 30) }, label = { Text(stringResource(R.string.d_id)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        PickField(whenT, stringResource(R.string.d_when), isError = tried && !whenOk, onClear = { whenT = "" }) {
            val start = Inputs.moment(whenT) ?: LocalDateTime.now()
            pickDay(ctx, start.toLocalDate()) { day ->
                TimePickerDialog(ctx, { _, h, m ->
                    val t = Inputs.format(day.atTime(h, m))
                    if (Inputs.moment(t) != null) whenT = t else Toast.makeText(ctx, R.string.bad_date, Toast.LENGTH_LONG).show()
                }, start.hour, start.minute, true).show()
            }
        }
        OutlinedTextField(whereT, { whereT = it.take(120) }, label = { Text(stringResource(R.string.d_where)) }, isError = tried && !whereOk, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(what, { what = it.take(400) }, label = { Text(stringResource(R.string.d_what)) }, modifier = Modifier.fillMaxWidth())
        if (intruders.isNotEmpty()) {
            Text(stringResource(R.string.decl_evidence_title), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            if (adFree) {
                Muted(stringResource(R.string.decl_evidence_pick))
                intruders.forEach { item ->
                    val checked = item.ts in selected
                    val stamp = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(item.ts))
                    val lensLabel = stringResource(if (item.lens == "back") R.string.lens_back else R.string.lens_front)
                    val toggle = {
                        val next = when {
                            checked -> selected - item.ts
                            selected.size < MAX_REPORT_PHOTOS -> selected + item.ts
                            else -> selected
                        }
                        selectedCsv = next.joinToString(",")
                    }
                    Row(
                        Modifier.fillMaxWidth().clickable { toggle() }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = checked, onCheckedChange = { toggle() })
                        EvidenceThumb(item)
                        Text("$stamp · $lensLabel", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
            } else {
                Muted(stringResource(R.string.decl_evidence_paid))
            }
        }
        if (building) LinearProgressIndicator(Modifier.fillMaxWidth())
        Button(
            onClick = {
                tried = true
                if (!ownerOk || !whenOk || !whereOk) {
                    Toast.makeText(ctx, R.string.need_decl, Toast.LENGTH_SHORT).show()
                    scope.launch { scroll.animateScrollTo(0) }
                    return@Button
                }
                val rtl = ctx.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
                val today = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date())
                val rows = listOf(
                    ctx.getString(R.string.sheet_owner) to owner,
                    ctx.getString(R.string.sheet_id) to ltr(idNo),
                    ctx.getString(R.string.sheet_phone) to p.name,
                    ctx.getString(R.string.sheet_imei1) to Imei.format(p.imei1),
                    ctx.getString(R.string.sheet_imei2) to Imei.format(p.imei2),
                    ctx.getString(R.string.sheet_serial) to ltr(p.serial),
                    ctx.getString(R.string.sheet_bought) to (if (Inputs.day(p.purchase) != null) ltr(p.purchase) else ""),
                    ctx.getString(R.string.sheet_when) to ltr(whenT),
                    ctx.getString(R.string.sheet_where) to whereT,
                    ctx.getString(R.string.sheet_what) to what,
                )
                val chosen = if (adFree) intruders.filter { it.ts in selected } else emptyList()
                building = true
                scope.launch {
                    val evidence = withContext(Dispatchers.IO) {
                        chosen.map { item ->
                            val stamp = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(item.ts))
                            val coords = if (item.lat != null && item.lng != null) String.format(Locale.US, "%.5f, %.5f", item.lat, item.lng) else ""
                            val map = if (item.lat != null && item.lng != null) "https://maps.google.com/?q=${item.lat},${item.lng}" else null
                            ReportEvidence(
                                label = ctx.getString(if (item.lens == "back") R.string.lens_back else R.string.lens_front),
                                timeText = ltr(stamp),
                                locationText = ltr(coords),
                                mapsUrl = map,
                                dataUrl = encodeEvidencePhoto(ctx, item),
                            )
                        }
                    }
                    val html = buildDeclarationHtml(
                        rtl = rtl,
                        title = ctx.getString(R.string.sheet_title),
                        rows = rows,
                        body = ctx.getString(R.string.sheet_body),
                        signedLine = "${ctx.getString(R.string.sheet_signed)} ${ltr(today)}",
                        signatureLabel = ctx.getString(R.string.sheet_sig),
                        note = ctx.getString(R.string.sheet_note),
                        evidenceTitle = ctx.getString(R.string.decl_evidence_title),
                        evidence = evidence,
                    )
                    building = false
                    printHtml(ctx, html)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !building,
        ) { Text(stringResource(R.string.print)) }
    }
}
