package com.lingguang.toolkit

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/**
 * User-added preset-JSON links for the "发现预设" list (v1.5.0).
 * Persisted in SharedPreferences as a JSON array of URL strings, in
 * the order the user added them. The list itself ships with the four
 * built-in presets' own JSON export (core PresetGallery
 * .discoveryBundles) as its first entries — those are bundled, not
 * stored here, and no URL is ever invented.
 */
object PresetLinkStore {
    private const val PREFS = "lingguang_preset_links"
    private const val KEY = "links"
    private val json = Json { ignoreUnknownKeys = true }

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray
                .mapNotNull { it.jsonPrimitive.contentOrNull }
        }.getOrElse { emptyList() }
    }

    fun add(context: Context, url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        val kept = (load(context) + clean).distinct()
        save(context, kept)
    }

    fun remove(context: Context, url: String) {
        save(context, load(context).filter { it != url })
    }

    private fun save(context: Context, links: List<String>) {
        val arr = JsonArray(links.map { JsonPrimitive(it) })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, json.encodeToString(JsonArray.serializer(), arr))
            .apply()
    }

    // ---- v1.6.0: preset-index links (a second discovery source) ----

    private const val KEY_INDEXES = "index_links"

    /** User-added preset-index JSON URLs ({"presets": [{name, url}]}) . */
    fun loadIndexes(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_INDEXES, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray
                .mapNotNull { it.jsonPrimitive.contentOrNull }
        }.getOrElse { emptyList() }
    }

    fun addIndex(context: Context, url: String) {
        val clean = url.trim()
        if (clean.isBlank()) return
        val kept = (loadIndexes(context) + clean).distinct()
        val arr = JsonArray(kept.map { JsonPrimitive(it) })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_INDEXES, json.encodeToString(JsonArray.serializer(), arr))
            .apply()
    }

    fun removeIndex(context: Context, url: String) {
        val kept = loadIndexes(context).filter { it != url }
        val arr = JsonArray(kept.map { JsonPrimitive(it) })
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_INDEXES, json.encodeToString(JsonArray.serializer(), arr))
            .apply()
    }
}
