package com.aicoba.asistenteks.editor

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class SegmentedReader(context: Context, private val onReady: (Boolean) -> Unit) : TextToSpeech.OnInitListener, AutoCloseable {
    private val tts = TextToSpeech(context.applicationContext, this)
    @Volatile private var ready = false
    override fun onInit(status: Int) { ready = status == TextToSpeech.SUCCESS; onReady(ready) }
    fun read(text: String, languageRanges: List<Pair<IntRange, String>>) {
        if (!ready || text.isBlank()) return
        tts.stop()
        val ranges = languageRanges.filter { (range, _) -> range.first >= 0 && range.last < text.length && !range.isEmpty() }.sortedBy { it.first }
        if (ranges.isEmpty()) { speak(text, "und"); return }
        var cursor = 0
        ranges.forEach { (range, language) ->
            if (range.first > cursor) speak(text.substring(cursor, range.first), "und")
            speak(text.substring(range.first, range.last + 1), language); cursor = range.last + 1
        }
        if (cursor < text.length) speak(text.substring(cursor), "und")
    }
    private fun speak(text: String, language: String) {
        tts.language = when (language) { "ar" -> Locale("ar"); "id" -> Locale("id", "ID"); "en" -> Locale.US; else -> Locale.getDefault() }
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "asisten-${System.nanoTime()}")
    }
    override fun close() { tts.stop(); tts.shutdown() }
}
