package com.aicoba.asistenteks.dictation
object WhisperNative {
    init { System.loadLibrary("asisten_whisper") }
    external fun init(modelPath: String): Long
    external fun free(context: Long)
    external fun transcribe(context: Long, samples: FloatArray, languageTag: String): String
    external fun detectedLanguage(context: Long): String
}
