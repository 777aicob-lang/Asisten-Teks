package com.aicoba.asistenteks.data

import com.aicoba.asistenteks.editor.LanguageSegment

data class TextDocument(
    val id: String,
    val title: String,
    val label: String = "",
    val folder: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
    val body: String = "",
    val segments: List<LanguageSegment> = emptyList(),
)
