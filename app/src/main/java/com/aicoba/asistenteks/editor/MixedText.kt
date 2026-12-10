package com.aicoba.asistenteks.editor

import androidx.compose.ui.text.style.ResolvedTextDirection
import java.util.Locale

data class LanguageSegment(val start: Int, val endExclusive: Int, val language: String)

object MixedText {
    fun paragraphDirection(text: String): ResolvedTextDirection {
        var arabic = 0
        var latin = 0
        for (char in text) {
            when {
                char in '\u0600'..'\u06FF' || char in '\u0750'..'\u077F' || char in '\u08A0'..'\u08FF' -> arabic += 2
                Character.isLetter(char) && (char in 'A'..'Z' || char in 'a'..'z') -> latin += 4
                Character.isLetter(char) -> latin++
            }
        }
        return if (arabic > latin) ResolvedTextDirection.Rtl else ResolvedTextDirection.Ltr
    }
    fun detectPhraseLanguage(text: String): String {
        if (text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF' }) return "ar"
        val words = Regex("[A-Za-z]+(?:'[A-Za-z]+)?").findAll(text.lowercase(Locale.ROOT)).map { it.value }.toSet()
        val id = words.intersect(INDONESIAN_CUES).size; val en = words.intersect(ENGLISH_CUES).size
        return when { id > en && id > 0 -> "id"; en > id && en > 0 -> "en"; else -> "und" }
    }
    private val INDONESIAN_CUES = setOf("yang", "dan", "di", "ke", "dari", "untuk", "ini", "itu", "saya", "tidak", "dengan", "apa", "ada", "akan", "pada", "karena", "sudah", "belum", "bisa", "tolong", "terima", "kasih")
    private val ENGLISH_CUES = setOf("the", "and", "is", "are", "to", "of", "for", "this", "that", "i", "you", "not", "with", "what", "there", "will", "have", "can", "please", "thanks", "thank", "was", "were")
}
fun inferredSegments(text: String): List<LanguageSegment> = Regex("[^\\s]+(?:\\s+[^\\s]+)*").findAll(text).map { match -> LanguageSegment(match.range.first, match.range.last + 1, MixedText.detectPhraseLanguage(match.value)) }.toList()
