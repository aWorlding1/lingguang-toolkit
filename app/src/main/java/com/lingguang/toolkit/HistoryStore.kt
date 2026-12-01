package com.lingguang.toolkit

import android.content.Context
import android.util.Base64
import com.lingguang.toolkit.core.extract.ShareMeta
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Local history of recent extractions (v1.1.0): name + time + bundle dir
 * + the bundle's _meta.json, kept in SharedPreferences (max 10 entries).
 * Tapping an entry re-opens its bundle as the current one, so the user
 * can package/share it again without re-extracting. The meta JSON is
 * Base64-encoded so tabs/newlines inside it can't break the storage.
 */
object HistoryStore {
    private const val PREFS = "lingguang_history"
    private const val KEY = "entries"
    private const val MAX = 10

    data class Entry(
        val appName: String,
        val version: String?,
        val timeMillis: Long,
        val bundleDir: String,
        val metaJson: String,
    )

    fun load(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "") ?: ""
        if (raw.isBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split("\t")
            if (parts.size != 5) return@mapNotNull null
            val metaJson = runCatching {
                String(Base64.decode(parts[4], Base64.NO_WRAP), Charsets.UTF_8)
            }.getOrNull() ?: return@mapNotNull null
            Entry(
                appName = parts[0],
                version = parts[1].ifEmpty { null },
                timeMillis = parts[2].toLongOrNull() ?: return@mapNotNull null,
                bundleDir = parts[3],
                metaJson = metaJson,
            )
        }
    }

    fun record(context: Context, meta: ShareMeta, bundleDir: File) {
        val entry = Entry(
            appName = meta.appName ?: "未命名应用",
            version = meta.version,
            timeMillis = System.currentTimeMillis(),
            bundleDir = bundleDir.absolutePath,
            metaJson = Json.encodeToString(JsonObject.serializer(), meta.toJsonObject()),
        )
        val kept = (listOf(entry) + load(context))
            .distinctBy { it.bundleDir }
            .take(MAX)
        save(context, kept)
    }

    fun remove(context: Context, bundleDir: String) {
        save(context, load(context).filter { it.bundleDir != bundleDir })
    }

    private fun save(context: Context, entries: List<Entry>) {
        val raw = entries.joinToString("\n") { e ->
            listOf(
                e.appName.replace("\t", " ").replace("\n", " "),
                e.version ?: "",
                e.timeMillis.toString(),
                e.bundleDir,
                Base64.encodeToString(e.metaJson.toByteArray(Charsets.UTF_8), Base64.NO_WRAP),
            ).joinToString("\t")
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, raw).apply()
    }

    /** Raw store string, for the full-set backup (v1.3.0). */
    fun raw(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun restoreRaw(context: Context, raw: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, raw).apply()
    }

    /** Rebuild the ShareMeta a history entry was recorded with. */
    fun metaOf(entry: Entry): ShareMeta? = runCatching {
        val obj = Json.parseToJsonElement(entry.metaJson).jsonObject
        fun s(key: String): String? = obj[key]?.jsonPrimitive?.contentOrNull
        ShareMeta(
            shareUrl = s("share_url") ?: "",
            shareId = s("shareId") ?: "",
            shareTitle = s("share_title"),
            contentId = s("contentId"),
            contentType = s("contentType"),
            appName = s("appName"),
            packageUrl = s("packageUrl"),
            version = s("version"),
            artifactId = s("artifactId"),
            prompt = s("prompt"),
            summary = s("summary"),
            appDesc = s("appDesc"),
            mainScript = s("mainScript"),
            author = s("author"),
            instanceId = s("instanceId"),
            structure = s("structure") ?: "standard",
        )
    }.getOrNull()
}
