package com.aicoba.asistenteks.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class DocumentRepository(context: Context) {
    private val preferences = context.getSharedPreferences("documents", Context.MODE_PRIVATE)

    fun all(): List<TextDocument> = runCatching {
        val array = JSONArray(preferences.getString("items", "[]") ?: "[]")
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            TextDocument(item.getString("id"), item.getString("title"), item.optString("label"), item.optString("folder"), item.optLong("updatedAt"), item.optString("body"), decodeSegments(item.optJSONArray("segments") ?: JSONArray()))
        }.sortedByDescending { it.updatedAt }
    }.getOrDefault(emptyList())

    fun create(): TextDocument = TextDocument(id = UUID.randomUUID().toString(), title = "Dokumen baru").also(::save)
    fun save(document: TextDocument): TextDocument {
        val updated = document.copy(updatedAt = System.currentTimeMillis())
        val array = JSONArray()
        (all().filterNot { it.id == updated.id } + updated).forEach { doc -> array.put(encode(doc)) }
        preferences.edit().putString("items", array.toString()).apply()
        return updated
    }
    fun delete(id: String) {
        val array = JSONArray()
        all().filterNot { it.id == id }.forEach { array.put(encode(it)) }
        preferences.edit().putString("items", array.toString()).apply()
    }
    private fun encode(doc: TextDocument) = JSONObject().apply {
        put("id", doc.id); put("title", doc.title); put("label", doc.label); put("folder", doc.folder); put("updatedAt", doc.updatedAt); put("body", doc.body)
        put("segments", JSONArray().apply { doc.segments.forEach { put(JSONObject().put("start", it.start).put("end", it.endExclusive).put("language", it.language)) } })
    }
    private fun decodeSegments(array: JSONArray) = (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        LanguageSegment(item.optInt("start"), item.optInt("end"), item.optString("language", "und"))
    }
}
