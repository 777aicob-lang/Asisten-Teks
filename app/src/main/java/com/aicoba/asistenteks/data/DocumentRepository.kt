package com.aicoba.asistenteks.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class DocumentRepository(context: Context) {
    private val preferences = context.getSharedPreferences("documents", Context.MODE_PRIVATE)

    fun all(): List<TextDocument> = runCatching {
        val source = preferences.getString("items", "[]") ?: "[]"
        val array = JSONArray(source)
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            TextDocument(
                id = item.getString("id"), title = item.getString("title"),
                label = item.optString("label"), folder = item.optString("folder"),
                updatedAt = item.optLong("updatedAt"), body = item.optString("body"),
                segments = decodeSegments(item.optJSONArray("segments") ?: JSONArray()),
            )
        }.sortedByDescending { it.updatedAt }
    }.getOrDefault(emptyList())

    fun create(): TextDocument = TextDocument(id = UUID.randomUUID().toString(), title = "Dokumen baru").also(::save)

    fun save(document: TextDocument): TextDocument {
        val updated = document.copy(updatedAt = System.currentTimeMillis())
        val documents = all().filterNot { it.id == updated.id } + updated
        val array = JSONArray()
        documents.forEach { doc ->
            array.put(JSONObject().apply {
                put("id", doc.id); put("title", doc.title); put("label", doc.label)
                put("folder", doc.folder); put("updatedAt", doc.updatedAt); put("body", doc.body)
                put("segments", encodeSegments(doc.segments))
            })
        }
        preferences.edit().putString("items", array.toString()).apply()
        return updated
    }

    fun delete(id: String) {
        val array = JSONArray()
        all().filterNot { it.id == id }.forEach { doc ->
            array.put(JSONObject().apply {
                put("id", doc.id); put("title", doc.title); put("label", doc.label)
                put("folder", doc.folder); put("updatedAt", doc.updatedAt); put("body", doc.body)
                put("segments", encodeSegments(doc.segments))
            })
        }
        preferences.edit().putString("items", array.toString()).apply()
    }

    private fun encodeSegments(segments: List<com.aicoba.asistenteks.editor.LanguageSegment>) = JSONArray().apply {
        segments.forEach { put(JSONObject().put("start", it.start).put("end", it.endExclusive).put("language", it.language)) }
    }

    private fun decodeSegments(array: JSONArray) = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        com.aicoba.asistenteks.editor.LanguageSegment(item.optInt("start"), item.optInt("end"), item.optString("language", "und"))
    }
}
