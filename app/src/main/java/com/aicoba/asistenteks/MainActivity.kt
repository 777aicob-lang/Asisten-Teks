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
        super.onCreate(savedInstanceState)
        repository = DocumentRepository(this)
        whisperEngine = runCatching { WhisperCppEngine(this) }.getOrNull()
        whisperModels = WhisperModelManager(this)
        setContent { AsistenTeksApp(repository, ::shareDocument, ::speakDocument, ::downloadWhisperModel, ::startWhisper, ::stopWhisper) }
    }

    private fun downloadWhisperModel(model: String, progress: (Long, Long) -> Unit, complete: (Boolean) -> Unit) {
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        whisperModels?.download(model, progress) { result ->
            if (result.isSuccess) {
                val engine = whisperEngine
                if (engine == null) main.post { complete(false) }
                else engine.loadModel(model).whenComplete { loaded, _ -> main.post { complete(loaded == true) } }
            } else main.post { complete(false) }
        } ?: main.post { complete(false) }
    }

    private fun startWhisper(language: String, onPhrase: (String, String) -> Unit, onState: (Boolean, String?) -> Unit) {
        val engine = whisperEngine
        if (engine == null) { onState(false, "Whisper native belum dimuat; gunakan dikte Android."); return }
        if (!engine.isLoaded()) { onState(false, "Unduh dan muat model Whisper sebelum memakai dikte offline."); return }
        engine.startPhraseCapture(language, { phrase, detected -> runOnUiThread { onPhrase(phrase, detected) } }) { error -> runOnUiThread { onState(false, error) } }
        onState(true, null)
    }

    private fun stopWhisper() { whisperEngine?.stopPhraseCapture() }

    private fun speakDocument(text: String, segments: List<LanguageSegment>) {
        if (reader == null) reader = SegmentedReader(this) { ready -> if (!ready) runOnUiThread { android.widget.Toast.makeText(this, "TTS tidak tersedia.", android.widget.Toast.LENGTH_SHORT).show() } }
        val activeReader = reader ?: return
        val ranges = segments.mapNotNull { segment ->
            if (segment.start >= 0 && segment.endExclusive <= text.length && segment.endExclusive > segment.start) (segment.start until segment.endExclusive) to segment.language else null
        }
        activeReader.read(text, ranges)
    }

    private fun shareDocument(document: TextDocument) {
        val file = File(cacheDir, "${document.title.ifBlank { "dokumen" }}.txt")
        file.writeText(document.body, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"; putExtra(android.content.Intent.EXTRA_STREAM, uri); addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(android.content.Intent.createChooser(intent, "Bagikan teks"))
    }

    override fun onDestroy() {
        reader?.close()
        whisperEngine?.close()
        whisperModels?.close()
        super.onDestroy()
    }
}

@Composable
private fun AsistenTeksApp(
    repository: DocumentRepository,
    share: (TextDocument) -> Unit,
    speak: (String, List<LanguageSegment>) -> Unit,
    downloadWhisper: (String, (Long, Long) -> Unit, (Boolean) -> Unit) -> Unit,
    startWhisper: (String, (String, String) -> Unit, (Boolean, String?) -> Unit) -> Unit,
    stopWhisper: () -> Unit,
) {
    var documents by remember { mutableStateOf(repository.all()) }
    var selected by remember { mutableStateOf<TextDocument?>(null) }
    var query by remember { mutableStateOf("") }
    var activeFolder by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var exportError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val (title, body) = DocumentFileCodec.read(context, uri)
            selected = repository.save(repository.create().copy(title = title, body = body)); documents = repository.all()
        }.onFailure { message = "Impor gagal: ${it.message ?: "format tidak dapat dibaca"}" }
    }
    var pendingExport by remember { mutableStateOf<TextDocument?>(null) }
    val exportTxtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri -> writeExport(uri, pendingExport, { u, doc -> DocumentFileCodec.writeTxt(context.contentResolver, u, doc) }, { exportError = it }) }
    val exportDocxLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")) { uri -> writeExport(uri, pendingExport, { u, doc -> DocumentFileCodec.writeDocx(context.contentResolver, u, doc) }, { exportError = it }) }
    val exportPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> writeExport(uri, pendingExport, { u, doc -> DocumentFileCodec.writePdf(context.contentResolver, u, doc) }, { exportError = it }) }
    fun refresh() { documents = repository.all() }
    fun filename(doc: TextDocument, ext: String) = doc.title.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "dokumen" } + ext

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            val doc = selected
            if (doc == null) {
                LibraryScreen(documents, query, { query = it }, activeFolder, { activeFolder = it },
                    onCreate = { selected = repository.create() },
                    onImport = { importLauncher.launch(arrayOf("text/plain", "text/*", "application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")) },
                    onOpen = { selected = it }, onDelete = { repository.delete(it.id); refresh() })
            } else {
                EditorScreen(
                    document = doc,
                    onBack = { selected = null; refresh() },
                    onSave = { edited -> selected = repository.save(edited); refresh(); message = "Tersimpan" },
                    onShare = { edited -> share(edited) },
                    onExport = { edited -> pendingExport = edited; exportTxtLauncher.launch(filename(edited, ".txt")) },
                    onExportDocx = { edited -> pendingExport = edited; exportDocxLauncher.launch(filename(edited, ".docx")) },
                    onExportPdf = { edited -> pendingExport = edited; exportPdfLauncher.launch(filename(edited, ".pdf")) },
                    onSpeak = { text, segments -> speak(text, segments) },
                    onDownloadWhisper = downloadWhisper, onStartWhisper = startWhisper, onStopWhisper = stopWhisper,
                    message = message, onMessageShown = { message = null },
                    externalError = exportError, onExternalErrorShown = { exportError = null },
                )
            }
        }
    }
}

private fun writeExport(uri: android.net.Uri?, doc: TextDocument?, writer: (android.net.Uri, TextDocument) -> Unit, onError: (String) -> Unit) {
    if (uri == null || doc == null) return
    runCatching { writer(uri, doc) }.onFailure { onError("Ekspor gagal: ${it.message ?: "tidak dapat menulis file"}") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreen(
    documents: List<TextDocument>, query: String, onQuery: (String) -> Unit,
    activeFolder: String?, onFolder: (String?) -> Unit,
    onCreate: () -> Unit, onImport: () -> Unit,
    onOpen: (TextDocument) -> Unit, onDelete: (TextDocument) -> Unit,
) {
    val folders = documents.map { it.folder }.filter { it.isNotBlank() }.distinct()
    val visible = documents.filter { doc ->
        (activeFolder == null || doc.folder == activeFolder) &&
            (query.isBlank() || doc.title.contains(query, true) || doc.label.contains(query, true) || doc.body.contains(query, true))
    }
    Scaffold(topBar = { TopAppBar(title = { Text("Asisten Teks") }, actions = {
        IconButton(onClick = onCreate) { Icon(Icons.Default.Add, contentDescription = "Dokumen baru") }
    }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Cari teks") }, leadingIcon = { Icon(Icons.Default.Search, null) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { onFolder(null) }, label = { Text("Semua folder") }, enabled = activeFolder != null)
                folders.forEach { folder -> AssistChip(onClick = { onFolder(folder) }, label = { Text(folder) }, enabled = activeFolder != folder) }
            }
            OutlinedButton(onClick = onImport) { Icon(Icons.Default.UploadFile, null); Text("Impor TXT / DOCX / PDF") }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.id }) { document ->
                    Card(onClick = { onOpen(document) }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(document.title, style = MaterialTheme.typography.titleMedium)
                                Text(listOf(document.label, document.folder, DateFormat.getDateInstance().format(Date(document.updatedAt))).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
                                Text(document.body.take(120), style = MaterialTheme.typography.bodyMedium)
                            }
                            IconButton(onClick = { onDelete(document) }) { Icon(Icons.Default.Delete, contentDescription = "Hapus") }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorScreen(
    document: TextDocument,
    onBack: () -> Unit,
    onSave: (TextDocument) -> Unit,
    onShare: (TextDocument) -> Unit,
    onExport: (TextDocument) -> Unit,
    onExportDocx: (TextDocument) -> Unit,
    onExportPdf: (TextDocument) -> Unit,
    onSpeak: (String, List<LanguageSegment>) -> Unit,
    onDownloadWhisper: (String, (Long, Long) -> Unit, (Boolean) -> Unit) -> Unit,
    onStartWhisper: (String, (String, String) -> Unit, (Boolean, String?) -> Unit) -> Unit,
    onStopWhisper: () -> Unit,
    message: String?, onMessageShown: () -> Unit,
    externalError: String?, onExternalErrorShown: () -> Unit,
) {
    var title by remember(document.id) { mutableStateOf(document.title) }
    var label by remember(document.id) { mutableStateOf(document.label) }
    var folder by remember(document.id) { mutableStateOf(document.folder) }
    var bodyValue by remember(document.id) { mutableStateOf(TextFieldValue(document.body, TextRange(document.body.length))) }
    var segments by remember(document.id) { mutableStateOf(document.segments) }
    val body = bodyValue.text
    var dictationError by remember { mutableStateOf<String?>(null) }
    var isDictating by remember { mutableStateOf(false) }
    var offlineMode by remember { mutableStateOf(false) }
    var whisperStatus by remember { mutableStateOf("Model Whisper opsional; dikte perangkat tersedia.") }
    var whisperProgress by remember { mutableStateOf("") }
    val context = LocalContext.current
    val recognizerEngine = remember { AndroidSpeechRecognizerEngine(context) }
    var language by remember(document.id) { mutableStateOf("AUTO") }
    val insertPhrase: (String, String) -> Unit = { phrase, detectedLanguage ->
        val current = bodyValue
        val start = current.selection.min.coerceIn(0, current.text.length)
        val end = current.selection.max.coerceIn(start, current.text.length)
        val prefix = if (start > 0 && !current.text[start - 1].isWhitespace()) " " else ""
        val inserted = prefix + phrase
        val updated = current.text.replaceRange(start, end, inserted)
        bodyValue = TextFieldValue(updated, TextRange(start + inserted.length))
        segments = inferredSegments(updated).toMutableList().apply {
            if (inserted.isNotBlank()) add(LanguageSegment(start, start + inserted.length, detectedLanguage))
        }.sortedBy { it.start }.distinctBy { it.start to it.endExclusive }
    }
    val startListening: () -> Unit = {
        val onResult: (String, String) -> Unit = { phrase, detectedLanguage ->
            insertPhrase(phrase, detectedLanguage)
            if (offlineMode && isDictating) android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ if (isDictating) startListening() }, 120)
        }
        val onState: (Boolean, String?) -> Unit = { active, error -> isDictating = active; if (error != null) dictationError = error }
        if (offlineMode) onStartWhisper(language, onResult, onState) else recognizerEngine.start(language, onResult, onState)
    }
    val microphonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startListening() else dictationError = "Izin mikrofon belum diberikan."
    }
    DisposableEffect(recognizerEngine) { onDispose { recognizerEngine.stop(); onStopWhisper() } }
    var showSaveAlert by remember { mutableStateOf(false) }
    if (dictationError != null) AlertDialog(onDismissRequest = { dictationError = null }, confirmButton = { TextButton(onClick = { dictationError = null }) { Text("OK") } }, text = { Text(dictationError.orEmpty()) })
    if (externalError != null) AlertDialog(onDismissRequest = onExternalErrorShown, confirmButton = { TextButton(onClick = onExternalErrorShown) { Text("OK") } }, text = { Text(externalError) })
    if (message != null) AlertDialog(onDismissRequest = onMessageShown, confirmButton = { TextButton(onClick = onMessageShown) { Text("OK") } }, text = { Text(message) })
    if (showSaveAlert) AlertDialog(
        onDismissRequest = { showSaveAlert = false }, title = { Text("Simpan perubahan?") },
        text = { Text("Perubahan akan disimpan di perpustakaan.") },
        confirmButton = { TextButton(onClick = { showSaveAlert = false; onSave(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Text("Simpan") } },
        dismissButton = { TextButton(onClick = { showSaveAlert = false; onBack() }) { Text("Buang") } },
    )
    Scaffold(topBar = { TopAppBar(
        title = { Text("Editor") }, navigationIcon = { IconButton(onClick = {
            val hasChanges = title != document.title || label != document.label || folder != document.folder || body != document.body
            if (hasChanges) showSaveAlert = true else onBack()
        }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali") } },
        actions = { IconButton(onClick = { onSave(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Icon(Icons.Default.Save, contentDescription = "Simpan") } },
    ) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Judul") }, textStyle = MaterialTheme.typography.titleLarge)
            OutlinedTextField(value = label, onValueChange = { label = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Label (opsional)") })
            OutlinedTextField(value = folder, onValueChange = { folder = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Folder (opsional)") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = { offlineMode = false }, label = { Text("Android") }, enabled = offlineMode)
                AssistChip(onClick = { offlineMode = true }, label = { Text("Whisper offline") }, enabled = !offlineMode)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AUTO", "AR", "ID", "EN").forEach { key ->
                    AssistChip(onClick = { language = key }, label = { Text(if (key == "AUTO") "Otomatis" else key) }, enabled = language != key)
                }
            }
            Text(if (offlineMode) "Whisper memakai deteksi bahasa per frasa; pilih kunci AR/ID/EN untuk frasa ambigu. Teks campuran memakai BiDi Unicode." else "Jeda singkat membatasi frasa. Pilih kunci AR/ID/EN atau Otomatis; layanan Android menentukan bahasa. Teks campuran memakai BiDi Unicode.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = bodyValue, onValueChange = { bodyValue = it; segments = inferredSegments(it.text) }, modifier = Modifier.fillMaxWidth().height(330.dp),
                label = { Text("Tulis teks Arab, Indonesia, dan English") },
                textStyle = TextStyle(fontSize = 18.sp, textDirection = MixedText.paragraphDirection(body), lineHeight = 28.sp), minLines = 10,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (isDictating) {
                            if (offlineMode) onStopWhisper() else recognizerEngine.stop()
                            isDictating = false
                        } else if (androidx.core.content.ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED) startListening()
                        else microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
                    }) { Icon(Icons.Default.Mic, contentDescription = null); Text(if (isDictating) "Selesai dikte" else "Dikte") }
                    OutlinedButton(onClick = { onShare(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Icon(Icons.Default.Share, null); Text("Bagikan") }
                }
                OutlinedButton(onClick = { onExport(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Icon(Icons.Default.UploadFile, null); Text("Ekspor sebagai TXT") }
                OutlinedButton(onClick = { onSpeak(body, segments.ifEmpty { inferredSegments(body) }) }) { Icon(Icons.Default.VolumeUp, null); Text("Bacakan") }
                OutlinedButton(onClick = { onExportDocx(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Text("Ekspor DOCX") }
                OutlinedButton(onClick = { onExportPdf(document.copy(title = title, label = label, folder = folder, body = body, segments = segments.ifEmpty { inferredSegments(body) })) }) { Text("Ekspor PDF") }
            }
            Text("Whisper.cpp memproses audio di perangkat setelah model dimuat. Dikte Android mungkin memerlukan jaringan; pilih mesin secara eksplisit.", style = MaterialTheme.typography.labelSmall)
            Text(whisperStatus + if (whisperProgress.isBlank()) "" else " · $whisperProgress", style = MaterialTheme.typography.labelSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    whisperStatus = "Mengunduh model small…"
                    onDownloadWhisper("small", { done, total -> whisperProgress = "${(done * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)}%" }, { ok -> whisperStatus = if (ok) "Model small siap (offline)." else "Unduhan terhenti/gagal. Ketuk lagi untuk melanjutkan." })
                }) { Text("Whisper small") }
                OutlinedButton(onClick = {
                    whisperStatus = "Mengunduh model medium…"
                    onDownloadWhisper("medium", { done, total -> whisperProgress = "${(done * 100 / total.coerceAtLeast(1)).coerceIn(0, 100)}%" }, { ok -> whisperStatus = if (ok) "Model medium siap (offline)." else "Unduhan terhenti/gagal. Ketuk lagi untuk melanjutkan." })
                }) { Text("Whisper medium") }
            }
        }
    }
}
