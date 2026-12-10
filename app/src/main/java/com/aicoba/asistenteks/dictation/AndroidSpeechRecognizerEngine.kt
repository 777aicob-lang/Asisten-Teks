package com.aicoba.asistenteks.dictation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** A single-phrase Android speech session. A result is emitted when the service closes a phrase. */
class AndroidSpeechRecognizerEngine(context: Context) : DictationEngine, RecognitionListener {
    override val id = "android-speech-recognizer"
    override fun supportedLanguages() = setOf("ar", "id", "en")

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var requestedLanguage = "AUTO"
    private var onPhrase: ((String, String) -> Unit)? = null
    private var onState: ((Boolean, String?) -> Unit)? = null

    fun start(language: String, onPhrase: (String, String) -> Unit, onState: (Boolean, String?) -> Unit) {
        stop()
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onState(false, "Layanan pengenalan suara tidak tersedia.")
            return
        }
        requestedLanguage = language
        this.onPhrase = onPhrase
        this.onState = onState
        active = true
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(appContext).also { it.setRecognitionListener(this) }
            listen()
            onState(true, null)
        } catch (_: Exception) {
            active = false; onState(false, "Tidak dapat memulai layanan pengenalan suara.")
        }
    }

    private fun listen() {
        val locale = when (requestedLanguage) {
            "AR" -> "ar-SA"
            "ID" -> "id-ID"
            "EN" -> "en-US"
            else -> Locale.getDefault().toLanguageTag()
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        recognizer?.startListening(intent)
    }

    fun stop() {
        active = false
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        onPhrase = null
        onState?.invoke(false, null)
        onState = null
    }

    override fun onResults(results: Bundle?) {
        val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        if (!phrase.isNullOrBlank()) onPhrase?.invoke(phrase, languageFor(phrase, requestedLanguage))
        if (active) main.postDelayed({
            if (active) runCatching { listen() }.onFailure {
                active = false
                onState?.invoke(false, "Sesi dikte berhenti dan perlu dimulai ulang.")
            }
        }, 120)
    }

    private fun languageFor(phrase: String, lock: String): String = when {
        lock == "AR" || (lock == "AUTO" && phrase.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF' }) -> "ar"
        lock == "EN" -> "en"
        lock == "ID" -> "id"
        lock == "AUTO" -> com.aicoba.asistenteks.editor.MixedText.detectPhraseLanguage(phrase)
        else -> "und"
    }

    override fun onError(error: Int) {
        if (!active) return
        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            main.postDelayed({
                if (active) runCatching { listen() }.onFailure {
                    active = false
                    onState?.invoke(false, "Sesi dikte berhenti dan perlu dimulai ulang.")
                }
            }, 160)
        } else {
            active = false
            val description = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Izin mikrofon belum diberikan."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Layanan suara memerlukan jaringan atau tidak dapat dijangkau."
                else -> "Dikte berhenti karena layanan suara mengalami masalah ($error)."
            }
            onState?.invoke(false, description)
            recognizer?.destroy(); recognizer = null
        }
    }

    override fun onReadyForSpeech(params: Bundle?) = Unit
    override fun onBeginningOfSpeech() = Unit
    override fun onRmsChanged(rmsdB: Float) = Unit
    override fun onBufferReceived(buffer: ByteArray?) = Unit
    override fun onEndOfSpeech() = Unit
    override fun onPartialResults(partialResults: Bundle?) = Unit
    override fun onEvent(eventType: Int, params: Bundle?) = Unit
}
