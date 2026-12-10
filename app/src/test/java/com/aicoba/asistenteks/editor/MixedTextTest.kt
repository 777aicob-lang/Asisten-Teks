package com.aicoba.asistenteks.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class MixedTextTest {
    @Test fun arabicDominantParagraphIsRtl() {
        assertEquals(androidx.compose.ui.text.style.ResolvedTextDirection.Rtl, MixedText.paragraphDirection("مرحبا hello"))
    }

    @Test fun latinDominantParagraphIsLtr() {
        assertEquals(androidx.compose.ui.text.style.ResolvedTextDirection.Ltr, MixedText.paragraphDirection("hello مرحبا"))
    }

    @Test fun arabicPhraseIsDetected() {
        assertEquals("ar", MixedText.detectPhraseLanguage("مرحبا بالعالم"))
    }
}
