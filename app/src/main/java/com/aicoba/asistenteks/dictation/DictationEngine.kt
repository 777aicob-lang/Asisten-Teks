package com.aicoba.asistenteks.dictation
interface DictationEngine { val id: String; fun supportedLanguages(): Set<String> }
class AndroidSpeechEngine : DictationEngine { override val id = "android-speech-recognizer"; override fun supportedLanguages() = setOf("ar", "id", "en") }
