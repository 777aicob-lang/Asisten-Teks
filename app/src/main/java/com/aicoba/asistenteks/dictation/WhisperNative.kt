package com.aicoba.asistenteks.dictation

/** JNI bindings kept separate from Android UI. */
object WhisperNative {
    init { System.loadLibrary("asisten_whisper") }
    external fun init(modelPath: String): Long
    external fun free(context: Long)
    external fun transcribe(context: Long, samples: FloatArray, languageTag: String): String
    external fun detectedLanguage(context: Long): String
}
