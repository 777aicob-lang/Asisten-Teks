package com.aicoba.asistenteks.dictation

/** Transcription options exposed by Asisten Teks. */
interface DictationEngine {
    val id: String
    fun supportedLanguages(): Set<String>
}

/** Android SpeechRecognizer fallback; behavior depends on the recognizer installed on the device. */
class AndroidSpeechEngine : DictationEngine {
    override val id: String = "android-speech-recognizer"
    override fun supportedLanguages(): Set<String> = setOf("ar", "id", "en")
}
