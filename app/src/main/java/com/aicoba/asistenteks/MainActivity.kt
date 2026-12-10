package com.aicoba.asistenteks

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextDirection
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
    private var whisperEngine: WhisperCppEngine? = null
    private var whisperModels: WhisperModelManager? = null
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState); repository = DocumentRepository(this)
        whisperEngine = runCatching { WhisperCppEngine(this) }.getOrNull(); whisperModels = WhisperModelManager(this)
        setContent { AsistenTeksApp(repository, ::shareDocument, ::speakDocument, ::downloadWhisperModel, ::startWhisper, ::stopWhisper) }
    }
    private fun downloadWhisperModel(model: String, progress: (Long, Long) -> Unit, complete: (Boolean) -> Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        whisperModels?.download(model, progress) { result ->
            if (result.isSuccess) { val engine = whisperEngine; if (engine == null) main.post { complete(false) } else Thread { val loaded = runCatching { engine.loadModel(model).get() }.getOrDefault(false); main.post { complete(loaded) } }.start() }
            else main.post { complete(false) }
        } ?: main.post { complete(false) }
    }
    private fun startWhisper(language: String, onPhrase: (String, String) -> Unit, onState: (Boolean, String?) -> Unit) {
        val engine = whisperEngine
        if (engine == null) { onState(false, "Whisper native belum dimuat; gunakan dikte Android."); return }
        if (!engine.isLoaded()) { onState(false, "Unduh dan muat model Whisper sebelum memakai dikte offline."); return }
        engine.startPhraseCapture(language, { phrase, detected -> runOnUiThread { onPhrase(phrase, detected) } }) { error -> runOnUiThread { onState(false, error) } }; onState(true, null)
    }
    private fun stopWhisper() { whisperEngine?.stopPhraseCapture() }
    private fun speakDocument(text: String, segments: List<LanguageSegment>) {
        if (reader == null) reader = SegmentedReader(this) { ready -> if (!ready) runOnUiThread { android.widget.Toast.makeText(this, "TTS tidak tersedia.", android.widget.Toast.LENGTH_SHORT).show() } }
        val ranges = segments.mapNotNull { segment -> if (segment.start >= 0 && segment.endExclusive <= text.length && segment.endExclusive > segment.start) (segment.start until segment.endExclusive) to segment.language else null }; reader?.read(text, ranges)
    }
    private fun shareDocument(document: TextDocument) {
        val file = File(cacheDir, "${document.title.ifBlank { "dokumen" }}.txt"); file.writeText(document.body, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_STREAM, uri); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        startActivity(android.content.Intent.createChooser(intent, "Bagikan teks"))
    }
    override fun onDestroy() { reader?.close(); whisperEngine?.close(); whisperModels?.close(); super.onDestroy() }
}

@Composable
private fun AsistenTeksApp(repository: DocumentRepository, share: (TextDocument) -> Unit, speak: (String, List<LanguageSegment>) -> Unit,
    downloadWhisper: (String, (Long, Long) -> Unit, (Boolean) -> Unit) -> Unit,
    startWhisper: (String, (String, String) -> Unit, (Boolean, String?) -> Unit) -> Unit, stopWhisper: () -> Unit) {
    var documents by remember { mutableStateOf(repository.all()) }; var selected by remember { mutableStateOf<TextDocument?>(null) }; var query by remember { mutableStateOf("") }; var activeFolder by remember { mutableStateOf<String?>(null) }; var message by remember { mutableStateOf<String?>(null) }; var exportError by remember { mutableStateOf<String?>(null)
    val context = LocalContext.current
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) runCatching { val (title, body) = DocumentFileCodec.read(context, uri); selected = repository.save(repository.create().copy(title = title, body = body)); documents = repository.all() }.onFailure { message = "Impor gagal: ${it.message ?: "format tidak dapat dibaca"}" } }
    var pendingExport by remember { mutableStateOf<TextDocument?>(null) }
    val exportTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> writeExport(uri, pendingExport, { u, d -> DocumentFileCodec.writeTxt(context.contentResolver, u, d) }, { exportError = it }) }
    val exportDocx = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) { uri -> writeExport(uri, pendingExport, { u, d -> DocumentFileCodec.writeDocx(context.contentResolver, u, d) }, { exportError = it }) }
    val exportPdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> writeExport(uri, pendingExport, { u, d -> DocumentFileCodec.writePdf(context.contentResolver, u, d) }, { exportError = it }) }
    fun refresh() { documents = repository.all() }; fun filename(doc: TextDocument, ext: String) = doc.title.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "dokumen" } + ext
    MaterialTheme { Surface(Modifier.fillMaxSize()) { val doc = selected
        if (doc == null) LibraryScreen(documents, query, { query = it }, activeFolder, { activeFolder = it }, onCreate = { selected = repository.create() }, onImport = { importLauncher.launch(arrayOf("text/plain", "text/*", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) }, onOpen = { selected = it }, onDelete = { repository.delete(it.id); refresh() })
        else EditorScreen(document = doc, onBack = { selected = null; refresh() }, onSave = { selected = repository.save(it); refresh(); message = "Tersimpan" }, onShare = share,
            onExport = { pendingExport = it; exportTxt.launch(filename(it, ".txt")) }, onExportDocx = { pendingExport = it; exportDocx.launch(filename(it, ".docx")) }, onExportPdf = { pendingExport = it; exportPdf.launch(filename(it, ".pdf")) },
            onSpeak = speak, onDownloadWhisper = downloadWhisper, onStartWhisper = startWhisper, onStopWhisper = stopWhisper, message = message, onMessageShown = { message = null }, externalError = exportError, onExternalErrorShown = { exportError = null })
    } }
}
private fun writeExport(uri: android.net.Uri?, doc: TextDocument?, writer: (android.net.Uri, TextDocument) -> Unit, onError: (String) -> Unit) { if (uri != null && doc != null) runCatching { writer(uri, doc) }.onFailure { onError("Ekspor gagal: ${it.message ?: "tidak dapat menulis file"}") } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreen(documents: List<TextDocument>, query: String, onQuery: (String) -> Unit, activeFolder: String?, onFolder: (String?) -> Unit, onCreate: () -> Unit, onImport: () -> Unit, onOpen: (TextDocument) -> Unit, onDelete: (TextDocument) -> Unit) {
    val folders = documents.map { it.folder }.filter { it.isNotBlank() }.distinct(); val visible = documents.filter { d -> (activeFolder == null || d.folder == activeFolder) && (query.isBlank() || d.title.contains(query, true) || d.label.contains(query, true) || d.body.contains(query, true)) }
    Scaffold(topBar = { TopAppBar(title = { Text("Asisten Teks") }, actions = { IconButton(onClick = onCreate) { Icon(Icons.Default.Add, "Dokumen baru") } }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Cari teks") }, leadingIcon = { Icon(Icons.Default.Search, null) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AssistChip(onClick = { onFolder(null) }, label = { Text("Semua folder") }, enabled = activeFolder != null); folders.forEach { f -> AssistChip(onClick = { onFolder(f) }, label = { Text(f) }, enabled = activeFolder != f) } }
            OutlinedButton(onClick = onImport) { Icon(Icons.Default.UploadFile, null); Text("Impor TXT / DOCX / PDF") }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) { items(visible, key = { it.id }) { d -> Card(onClick = { onOpen(d) }, modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(d.title, style = MaterialTheme.typography.titleMedium); Text(listOf(d.label, d.folder, DateFormat.getDateInstance().format(Date(d.updatedAt))).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall); Text(d.body.take(120), style = MaterialTheme.typography.bodyMedium) }; IconButton(onClick = { onDelete(d) }) { Icon(Icons.Default.Delete, "Hapus") } } } } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen(document: TextDocument, onBack: () -> Unit, onSave: (TextDocument) -> Unit, onShare: (TextDocument) -> Unit, onExport: (TextDocument) -> Unit, onExportDocx: (TextDocument) -> Unit, onExportPdf: (TextDocument) -> Unit, onSpeak: (String, List<LanguageSegment>) -> Unit,
    onDownloadWhisper: (String, (Long, Long) -> Unit, (Boolean) -> Unit) -> Unit, onStartWhisper: (String, (String, String) -> Unit, (Boolean, String?) -> Unit) -> Unit, onStopWhisper: () -> Unit,
    message: String?, onMessageShown: () -> Unit, externalError: String?, onExternalErrorShown: () -> Unit) {
    var title by remember(document.id) { mutableStateOf(document.title) }; var label by remember(document.id) { mutableStateOf(document.label) }; var folder by remember(document.id) { mutableStateOf(document.folder) }; var bodyValue by remember(document.id) { mutableStateOf(TextFieldValue(document.body, TextRange(document.body.length))) }; var segments by remember(document.id) { mutableStateOf(document.segments) }
    val body = bodyValue.text; var dictationError by remember { mutableStateOf<String?>(null) }; var isDictating by remember { mutableStateOf(false) }; var offlineMode by remember { mutableStateOf(false) }; var whisperStatus by remember { mutableStateOf("Model Whisper opsional; dikte perangkat tersedia.") }; var whisperProgress by remember { mutableStateOf("") }
    val context = LocalContext.current; val recognizer = remember { AndroidSpeechRecognizerEngine(context) }; var language by remember(document.id) { mutableStateOf("AUTO") }
    lateinit var startListening: () -> Unit
    val insert: (String, String) -> Unit = { phrase, lang -> val current = bodyValue; val start = current.selection.min.coerceIn(0, current.text.length); val end = current.selection.max.coerceIn(start, current.text.length); val prefix = if (start > 0 && !current.text[start-1].isWhitespace()) " " else ""; val inserted = prefix + phrase; val updated = current.text.replaceRange(start, end, inserted); bodyValue = TextFieldValue(updated, TextRange(start + inserted.length)); segments = inferredSegments(updated).toMutableList().apply { if (inserted.isNotBlank()) add(LanguageSegment(start, start + inserted.length, lang)) }.sortedBy { it.start }.distinctBy { it.start to it.endExclusive } }
    startListening = { val onResult: (String, String) -> Unit = { phrase, detected -> insert(phrase, detected); if (offlineMode && isDictating) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (isDictating) startListening() }, 120) }; val onState: (Boolean, String?) -> Unit = { active, error -> isDictating = active; if (error != null) dictationError = error }; if (offlineMode) onStartWhisper(language, onResult, onState) else recognizer.start(language, onResult, onState) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) startListening() else dictationError = "Izin mikrofon belum diberikan." }
    DisposableEffect(recognizer) { onDispose { recognizer.stop(); onStopWhisper() } }
    var showSave by remember { mutableStateOf(false) }
    if (dictationError != null) AlertDialog(onDismissRequest = { dictationError = null }, confirmButton = { TextButton(onClick = { dictationError = null }) { Text("OK") } }, text = { Text(dictationError.orEmpty()) })
    if (externalError != null) AlertDialog(onDismissRequest = onExternalErrorShown, confirmButton = { TextButton(onClick = onExternalErrorShown) { Text("OK") } }, text = { Text(externalError) })
    if (message != null) AlertDialog(onDismissRequest = onMessageShown, confirmButton = { TextButton(onClick = onMessageShown) { Text("OK") } }, text = { Text(message) })
    if (showSave) AlertDialog(onDismissRequest = { showSave = false }, title = { Text("Simpan perubahan?") }, text = { Text("Perubahan akan disimpan di perpustakaan.") }, confirmButton = { TextButton(onClick = { showSave = false; onSave(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Text("Simpan") } }, dismissButton = { TextButton(onClick = { showSave = false; onBack() }) { Text("Buang") } })
    Scaffold(topBar = { TopAppBar(title = { Text("Editor") }, navigationIcon = { IconButton(onClick = { if (title != document.title || label != document.label || folder != document.folder || body != document.body) showSave = true else onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali") } }, actions = { IconButton(onClick = { onSave(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Icon(Icons.Default.Save, "Simpan") } }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Judul") }, textStyle = MaterialTheme.typography.titleLarge)
            OutlinedTextField(label, { label = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Label (opsional)") })
            OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Folder (opsional)") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { AssistChip(onClick = { offlineMode = false }, label = { Text("Android") }, enabled = offlineMode); AssistChip(onClick = { offlineMode = true }, label = { Text("Whisper offline") }, enabled = !offlineMode) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("AUTO", "AR", "ID", "EN").forEach { key -> AssistChip(onClick = { language = key }, label = { Text(if (key == "AUTO") "Otomatis" else key) }, enabled = language != key) } }
            Text(if (offlineMode) "Whisper mendeteksi bahasa per frasa; pilih AR/ID/EN untuk frasa ambigu." else "Pilih kunci bahasa untuk layanan Android; perilaku ditentukan provider.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(value = bodyValue, onValueChange = { bodyValue = it; segments = inferredSegments(it.text) }, modifier = Modifier.fillMaxWidth().height(330.dp), label = { Text("Tulis teks Arab, Indonesia, dan English") }, textStyle = TextStyle(fontSize = 18.sp, textDirection = TextDirection.ContentOrLtr, lineHeight = 28.sp), minLines = 10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { if (isDictating) { if (offlineMode) onStopWhisper() else recognizer.stop(); isDictating = false } else if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startListening() else permission.launch(Manifest.permission.RECORD_AUDIO) }) { Icon(Icons.Default.Mic, null); Text(if (isDictating) "Selesai dikte" else "Dikte") }
                OutlinedButton(onClick = { onShare(document.copy(title = title, label = label, folder = folder, body = body, segments = segments)) }) { Icon(Icons.Default.Share, null); Text("Bagikan") }
            }
            OutlinedButton(onClick = { onExport(document.copy(title = title, label = label, folder = folder, body = body, segments = segments)) }) { Icon(Icons.Default.UploadFile, null); Text("Ekspor TXT") }
            OutlinedButton(onClick = { onSpeak(body, segments.ifEmpty { inferredSegments(body) }) }) { Icon(Icons.Default.VolumeUp, null); Text("Bacakan") }
            OutlinedButton(onClick = { onExportDocx(document.copy(title = title, label = label, folder = folder, body = body, segments = segments)) }) { Text("Ekspor DOCX") }
            OutlinedButton(onClick = { onExportPdf(document.copy(title = title, label = label, folder = folder, body = body, segments = segments)) }) { Text("Ekspor PDF") }
            Text("Whisper berjalan lokal setelah model dimuat; SpeechRecognizer Android mungkin memakai jaringan.", style = MaterialTheme.typography.labelSmall)
            Text(whisperStatus + if (whisperProgress.isBlank()) "" else " · $whisperProgress", style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("small", "medium").forEach { model -> OutlinedButton(onClick = { whisperStatus = "Mengunduh model $model…"; onDownloadWhisper(model, { done, total -> whisperProgress = "${(done * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)}%" }, { ok -> whisperStatus = if (ok) "Model $model siap (offline)." else "Unduhan gagal/terhenti. Ketuk lagi untuk mencoba melanjutkan." }) }) { Text("Whisper $model") } }
        }
    }
}
