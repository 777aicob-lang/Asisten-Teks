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
        val ranges = languageRanges.filter { (range, _) -> !range.isEmpty() && range.first >= 0 && range.last < text.length }.sortedBy { it.first }
        if (ranges.isEmpty()) { speak(text, "und"); return }
        var cursor = 0
        ranges.forEach { (range, language) ->
            val start = range.first.coerceAtLeast(cursor)
            if (start > cursor) speak(text.substring(cursor, start), "und")
            val end = range.last + 1
            if (end > start) speak(text.substring(start, end), language)
            cursor = maxOf(cursor, end)
        }
        if (cursor < text.length) speak(text.substring(cursor), "und")
    }
    private fun speak(text: String, language: String) {
        tts.language = when (language) { "ar" -> Locale("ar"); "id" -> Locale("id", "ID"); "en" -> Locale.US; else -> Locale.getDefault() }
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "asisten-${System.nanoTime()}")
    }
    override fun close() { tts.stop(); tts.shutdown() }
}
