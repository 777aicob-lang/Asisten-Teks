package com.aicoba.asistenteks.dictation

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class WhisperCppEngine(context: Context) : DictationEngine, AutoCloseable {
    override val id = "whisper.cpp-local"
    override fun supportedLanguages() = setOf("auto", "ar", "id", "en")
    private val modelDirectory = File(context.filesDir, "models")
    private val executor = Executors.newSingleThreadExecutor()
    private val recording = AtomicBoolean(false)
    @Volatile private var nativeContext = 0L
    @Volatile private var isClosed = false
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var recordingThread: Thread? = null
    fun modelFile(model: String) = File(modelDirectory, "ggml-$model.bin")
    fun isLoaded() = nativeContext != 0L
    fun loadModel(model: String): Future<Boolean> = executor.submit<Boolean> {
        if (isClosed) return@submit false
        val file = modelFile(model); if (!file.isFile || file.length() <= MIN_MODEL_BYTES) return@submit false
        if (nativeContext != 0L) WhisperNative.free(nativeContext)
        nativeContext = WhisperNative.init(file.absolutePath); nativeContext != 0L
    }
    fun startPhraseCapture(languageLock: String, onPhrase: (String, String) -> Unit, onError: (String) -> Unit) {
        if (isClosed) { onError("Whisper sudah ditutup."); return }
        val pointer = nativeContext; if (pointer == 0L) { onError("Model Whisper belum dimuat."); return }
        if (!recording.compareAndSet(false, true)) return
        recordingThread = thread(name = "whisper-phrase-capture") {
            val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
            if (min <= 0) { recording.set(false); onError("Perekam audio tidak tersedia."); return@thread }
            val audio = try { AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE, CHANNEL, ENCODING, maxOf(min, 8192)) } catch (_: Exception) { recording.set(false); onError("Mikrofon tidak dapat dibuka."); return@thread }
            if (audio.state != AudioRecord.STATE_INITIALIZED) { recording.set(false); audio.release(); onError("Mikrofon tidak dapat dibuka."); return@thread }
            recorder = audio; val samples = ArrayList<Float>(SAMPLE_RATE * 6); var heard = false; var quiet = 0; var failed = false
            try {
                audio.startRecording(); val chunk = ShortArray(2048)
                while (recording.get() && samples.size < MAX_SAMPLES) {
                    val count = audio.read(chunk, 0, chunk.size); if (count <= 0) continue
                    var energy = 0.0
                    for (i in 0 until count) { val value = chunk[i] / 32768f; samples.add(value); energy += value * value }
                    if (kotlin.math.sqrt(energy / count) > SILENCE_RMS) { heard = true; quiet = 0 } else if (heard) quiet += count * 1000 / SAMPLE_RATE
                    if (heard && quiet >= PAUSE_MS) break
                }
            } catch (_: Exception) { failed = true; recording.set(false); onError("Rekaman frasa gagal.") }
            finally { runCatching { audio.stop() }; audio.release(); recorder = null }
            recording.set(false); if (failed) return@thread
            if (!heard || samples.size < SAMPLE_RATE / 3) { onError("Frasa terlalu singkat atau tidak terdengar."); return@thread }
            executor.submit {
                try {
                    val lock = when (languageLock.uppercase(Locale.ROOT)) { "AR" -> "ar"; "ID" -> "id"; "EN" -> "en"; else -> "auto" }
                    val transcript = WhisperNative.transcribe(pointer, FloatArray(samples.size) { samples[it] }, lock).trim()
                    val detected = WhisperNative.detectedLanguage(pointer).ifBlank { "und" }
                    if (!isClosed && transcript.isNotBlank()) onPhrase(transcript, if (lock == "auto") detected else lock) else if (!isClosed) onError("Whisper tidak mengenali frasa.")
                } catch (_: Exception) { if (!isClosed) onError("Transkripsi Whisper gagal.") }
            }
        }
    }
    fun stopPhraseCapture() { recording.set(false); runCatching { recorder?.stop() }; recordingThread?.interrupt() }
    override fun close() { isClosed = true; stopPhraseCapture(); recordingThread?.join(750); executor.submit { if (nativeContext != 0L) WhisperNative.free(nativeContext); nativeContext = 0L }.get(); executor.shutdown() }
    private companion object { const val SAMPLE_RATE = 16_000; const val CHANNEL = AudioFormat.CHANNEL_IN_MONO; const val ENCODING = AudioFormat.ENCODING_PCM_16BIT; const val SILENCE_RMS = 0.012; const val PAUSE_MS = 650; const val MAX_SAMPLES = SAMPLE_RATE * 25; const val MIN_MODEL_BYTES = 10_000_000L }
}
