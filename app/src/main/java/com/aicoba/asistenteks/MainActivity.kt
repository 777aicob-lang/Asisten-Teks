package com.aicoba.asistenteks

import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.aicoba.asistenteks.data.DocumentRepository
import com.aicoba.asistenteks.data.TextDocument
import com.aicoba.asistenteks.editor.LanguageSegment
import com.aicoba.asistenteks.editor.MixedText
import com.aicoba.asistenteks.editor.SegmentedReader
import com.aicoba.asistenteks.editor.inferredSegments
import com.aicoba.asistenteks.files.DocumentFileCodec
import com.aicoba.asistenteks.dictation.AndroidSpeechRecognizerEngine
import com.aicoba.asistenteks.dictation.WhisperCppEngine
import com.aicoba.asistenteks.dictation.WhisperModelManager
import java.io.File
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private lateinit var repository: DocumentRepository
    private var reader: SegmentedReader? = null
    private var whisper: WhisperCppEngine? = null
    private var models: WhisperModelManager? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = DocumentRepository(this)
        whisper = runCatching { WhisperCppEngine(this) }.getOrNull()
        models = WhisperModelManager(this)
        setContent { App(repository, ::share, ::speak, ::downloadModel, ::startWhisper, ::stopWhisper) }
    }
    private fun downloadModel(name: String, progress: (Long, Long) -> Unit, done: (Boolean) -> Unit) {
        val handler = android.os.Handler(mainLooper)
        models?.download(name, progress) { result ->
            if (result.isFailure || whisper == null) handler.post { done(false) }
            else Thread { val ok = runCatching { whisper!!.loadModel(name).get() }.getOrDefault(false); handler.post { done(ok) } }.start()
        } ?: handler.post { done(false) }
    }
    private fun startWhisper(language: String, result: (String, String) -> Unit, state: (Boolean, String?) -> Unit) {
        val engine = whisper
        if (engine == null || !engine.isLoaded()) { state(false, "Model Whisper belum siap."); return }
        engine.startPhraseCapture(language, { text, lang -> runOnUiThread { result(text, lang) } }) { error -> runOnUiThread { state(false, error) } }
        state(true, null)
    }
    private fun stopWhisper() { whisper?.stopPhraseCapture() }
    private fun speak(text: String, segments: List<LanguageSegment>) {
        if (reader == null) reader = SegmentedReader(this) { }
        val ranges = segments.mapNotNull { s -> if (s.start >= 0 && s.endExclusive <= text.length && s.endExclusive > s.start) (s.start until s.endExclusive) to s.language else null }
        reader?.read(text, ranges)
    }
    private fun share(doc: TextDocument) {
        val file = File(cacheDir, "shared.txt").apply { writeText(doc.body, Charsets.UTF_8) }
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(Intent.createChooser(intent, "Bagikan teks"))
    }
    override fun onDestroy() { reader?.close(); whisper?.close(); models?.close(); super.onDestroy() }
}

@Composable
private fun App(repo: DocumentRepository, share: (TextDocument) -> Unit, speak: (String, List<LanguageSegment>) -> Unit,
    download: (String, (Long, Long) -> Unit, (Boolean) -> Unit) -> Unit,
    startWhisper: (String, (String, String) -> Unit, (Boolean, String?) -> Unit) -> Unit, stopWhisper: () -> Unit) {
    var docs by remember { mutableStateOf(repo.all()) }
    var selected by remember { mutableStateOf<TextDocument?>(null) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<TextDocument?>(null) }
    val context = LocalContext.current
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { val (title, body) = DocumentFileCodec.read(context, uri); selected = repo.save(repo.create().copy(title = title, body = body)); docs = repo.all() }.onFailure { error = it.message ?: "Impor gagal" }
    }
    fun exportWith(uri: android.net.Uri?, writer: (android.net.Uri, TextDocument) -> Unit) { if (uri != null && pending != null) runCatching { writer(uri, pending!!) }.onFailure { error = it.message ?: "Ekspor gagal" } }
    val txt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { exportWith(it) { u,d -> DocumentFileCodec.writeTxt(context.contentResolver,u,d) } }
    val docx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) { exportWith(it) { u,d -> DocumentFileCodec.writeDocx(context.contentResolver,u,d) } }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { exportWith(it) { u,d -> DocumentFileCodec.writePdf(context.contentResolver,u,d) } }
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            val doc = selected
            if (doc == null) {
                Scaffold(topBar = { TopAppBar(title = { Text("Asisten Teks") }, actions = { IconButton(onClick = { selected = repo.create() }) { Icon(Icons.Default.Add, "Baru") } }) }) { pad ->
                    Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Cari teks") }, leadingIcon = { Icon(Icons.Default.Search, null) })
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { importer.launch(arrayOf("text/plain", "text/*", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }) { Text("Impor") }
                        }
                        LazyColumn { items(docs.filter { it.title.contains(query, true) || it.body.contains(query, true) }) { item ->
                            Card(onClick = { selected = item }, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { Text(item.title, style = MaterialTheme.typography.titleMedium); Text(item.body.take(100)); Text(DateFormat.getDateInstance().format(Date(item.updatedAt)), style = MaterialTheme.typography.bodySmall) }
                                    IconButton(onClick = { repo.delete(item.id); docs = repo.all() }) { Icon(Icons.Default.Delete, "Hapus") }
                                }
                            }
                        } }
                    }
                }
            } else Editor(doc, onBack = { selected = null; docs = repo.all() }, onSave = { selected = repo.save(it); docs = repo.all() }, share = share,
                exportTxt = { pending = it; txt.launch(it.title + ".txt") }, exportDocx = { pending = it; docx.launch(it.title + ".docx") }, exportPdf = { pending = it; pdf.launch(it.title + ".pdf") },
                speak = speak, download = download, startWhisper = startWhisper, stopWhisper = stopWhisper)
            if (error != null) AlertDialog(onDismissRequest = { error = null }, confirmButton = { TextButton(onClick = { error = null }) { Text("OK") } }, text = { Text(error.orEmpty()) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Editor(doc: TextDocument, onBack: () -> Unit, onSave: (TextDocument) -> Unit, share: (TextDocument) -> Unit,
    exportTxt: (TextDocument) -> Unit, exportDocx: (TextDocument) -> Unit, exportPdf: (TextDocument) -> Unit, speak: (String, List<LanguageSegment>) -> Unit,
    download: (String, (Long, Long) -> Unit, (Boolean) -> Unit) -> Unit,
    startWhisper: (String, (String, String) -> Unit, (Boolean, String?) -> Unit) -> Unit, stopWhisper: () -> Unit) {
    var title by remember(doc.id) { mutableStateOf(doc.title) }
    var value by remember(doc.id) { mutableStateOf(TextFieldValue(doc.body, TextRange(doc.body.length))) }
    var label by remember(doc.id) { mutableStateOf(doc.label) }
    var folder by remember(doc.id) { mutableStateOf(doc.folder) }
    var offline by remember { mutableStateOf(false) }
    var active by remember { mutableStateOf(false) }
    var lang by remember { mutableStateOf("AUTO") }
    var status by remember { mutableStateOf("Dikte Android atau Whisper offline") }
    var progress by remember { mutableStateOf("") }
    var dictationError by remember { mutableStateOf<String?>(null) }
    var segments by remember(doc.id) { mutableStateOf(doc.segments) }
    val context = LocalContext.current
    val recognizer = remember { AndroidSpeechRecognizerEngine(context) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> if (granted) { recognizer.start(lang, { text, _ -> value = value.copy(text = value.text + text, selection = TextRange((value.text + text).length)) }, { running, msg -> active = running; dictationError = msg }) } else dictationError = "Izin mikrofon diperlukan." }
    DisposableEffect(recognizer) { onDispose { recognizer.stop(); stopWhisper() } }
    Scaffold(topBar = { TopAppBar(title = { Text("Editor") }, navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") } }, actions = { IconButton(onClick = { onSave(doc.copy(title = title, label = label, folder = folder, body = value.text, segments = segments.ifEmpty { inferredSegments(value.text) })) }) { Icon(Icons.Default.Save, "Simpan") } }) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Judul") })
            OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), label = { Text("Label") })
            OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth(), label = { Text("Folder") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AssistChip(onClick = { offline = false }, label = { Text("Android") }, enabled = offline); AssistChip(onClick = { offline = true }, label = { Text("Whisper offline") }, enabled = !offline) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("AUTO", "AR", "ID", "EN").forEach { k -> AssistChip(onClick = { lang = k }, label = { Text(k) }, enabled = lang != k) } }
            OutlinedTextField(value, { value = it; segments = inferredSegments(it.text) }, Modifier.fillMaxWidth().height(300.dp), label = { Text("Arab, Indonesia, English") }, textStyle = TextStyle(fontSize = 18.sp, lineHeight = 28.sp, textDirection = TextDirection.ContentOrLtr), minLines = 8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (active) { if (offline) stopWhisper() else recognizer.stop(); active = false } else if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) { if (offline) startWhisper(lang, { t,l -> val next = value.text + t; value = TextFieldValue(next, TextRange(next.length)); segments = segments + LanguageSegment(next.length-t.length, next.length, l) }, { on, msg -> active = on; dictationError = msg }) else permission.launch(Manifest.permission.RECORD_AUDIO) } else permission.launch(Manifest.permission.RECORD_AUDIO) }) { Icon(Icons.Default.Mic, null); Text(if (active) "Selesai" else "Dikte") }
                OutlinedButton(onClick = { share(doc.copy(title = title, label = label, folder = folder, body = value.text, segments = segments)) }) { Icon(Icons.Default.Share, null); Text("Bagikan") }
            }
            OutlinedButton(onClick = { exportTxt(doc.copy(title = title, label = label, folder = folder, body = value.text, segments = segments)) }) { Text("Ekspor TXT") }
            OutlinedButton(onClick = { exportDocx(doc.copy(title = title, label = label, folder = folder, body = value.text, segments = segments)) }) { Text("Ekspor DOCX") }
            OutlinedButton(onClick = { exportPdf(doc.copy(title = title, label = label, folder = folder, body = value.text, segments = segments)) }) { Text("Ekspor PDF") }
            OutlinedButton(onClick = { speak(value.text, segments.ifEmpty { inferredSegments(value.text) }) }) { Icon(Icons.Default.VolumeUp, null); Text("Bacakan") }
            Text(status + if (progress.isEmpty()) "" else " $progress", style = MaterialTheme.typography.bodySmall)
            listOf("small", "medium").forEach { model -> OutlinedButton(onClick = { status = "Unduh Whisper $model"; download(model, { d,t -> progress = "${(d*100/t.coerceAtLeast(1)).coerceIn(0,100)}%" }, { ok -> status = if (ok) "Model $model siap" else "Gagal/terhenti; coba tombol lagi" }) }) { Text("Whisper $model") }
        }
    }
    if (dictationError != null) AlertDialog(onDismissRequest = { dictationError = null }, confirmButton = { TextButton(onClick = { dictationError = null }) { Text("OK") } }, text = { Text(dictationError.orEmpty()) })
}
