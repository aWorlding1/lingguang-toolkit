package com.lingguang.toolkit.core.jobs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Preset-index discovery (v1.6.0, format v2 in v1.7.0) — a second
 * discovery source for "发现预设": a user-pasted preset-index JSON
 * (fetched over OkHttp by the app module). Pure parse + validate, no
 * Android APIs, so the rules are unit-testable.
 *
 * Index format:
 *   {"presets": [{"name": "...", "url": "https://...preset.json"}, ...]}
 *
 * v1.7.0 (format v2): entries gain two OPTIONAL fields on top of
 * the v1.6.0 {name, url}:
 *   - "description": any string (shown in the index list);
 *   - "minVersion": a non-negative integer (default 1) — the lowest
 *     app version the preset is meant for.
 * v1.8.0: two more OPTIONAL fields, parsed exactly like
 * description (present-but-null counts as absent; present
 * non-string → invalid entry):
 *   - "author": the preset author's display name (shown in the list);
 *   - "updated": when the preset was last updated, free text
 *     (shown in the list, e.g. "2026-11-29").
 * v1-format indexes (no new fields) still parse exactly as before.
 *
 * Every entry must have a non-blank name and a valid http(s) URL;
 * a present-but-wrong-typed description/minVersion is also invalid.
 * Invalid entries are LISTED on screen and skipped — never silently
 * dropped ([ParseResult.invalid] carries each bad entry with its
 * reason, and the UI shows them). A non-object top level, a missing
 * "presets" array, or unparseable JSON is a whole-index failure
 * (null result + [ParseResult] is not produced — the caller reports
 * "索引不是有效的 JSON" instead).
 */
object PresetIndex {

    data class IndexEntry(
        val name: String,
        val url: String,
        /** v1.7.0 (format v2): free-text description, shown in the list. */
        val description: String? = null,
        /** v1.7.0 (format v2): lowest app version the preset is meant for (default 1). */
        val minVersion: Int = 1,
        /** v1.8.0: preset author, shown in the list (null = not given). */
        val author: String? = null,
        /** v1.8.0: last-updated text, shown in the list (null = not given). */
        val updated: String? = null,
    )

    data class InvalidEntry(
        /** The raw entry as it appeared (name or URL, whichever the user can recognise). */
        val label: String,
        val reason: String,
    )

    data class ParseResult(
        val valid: List<IndexEntry>,
        /** Invalid entries, listed — never silently dropped. */
        val invalid: List<InvalidEntry>,
    ) {
        val hasInvalid: Boolean get() = invalid.isNotEmpty()
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Parse index JSON text. Null when the text is not an index at all. */
    fun parse(text: String): ParseResult? {
        val obj = runCatching {
            json.parseToJsonElement(text) as? JsonObject
        }.getOrNull() ?: return null
        val arr = obj["presets"] as? JsonArray ?: return null
        val valid = ArrayList<IndexEntry>()
        val invalid = ArrayList<InvalidEntry>()
        for (el in arr) {
            val entryObj = el as? JsonObject
            if (entryObj == null) {
                invalid.add(InvalidEntry(el.toString(), "不是一个 JSON 对象"))
                continue
            }
            val name = entryObj["name"]?.jsonPrimitive?.contentOrNull
            val url = entryObj["url"]?.jsonPrimitive?.contentOrNull
            val label = name?.takeIf { it.isNotBlank() } ?: url ?: "(空条目)"
            // v1.7.0 (format v2): description must be a string when
            // present (null counts as absent); minVersion must be a
            // non-negative integer when present (null counts as absent).
            // v1.8.0: author / updated follow the description rule
            // exactly (string when present, null counts as absent).
            val descriptionEl = entryObj["description"]
            val descriptionBad = descriptionEl != null && descriptionEl !is JsonNull &&
                (descriptionEl !is JsonPrimitive || !descriptionEl.isString)
            val authorEl = entryObj["author"]
            val authorBad = authorEl != null && authorEl !is JsonNull &&
                (authorEl !is JsonPrimitive || !authorEl.isString)
            val updatedEl = entryObj["updated"]
            val updatedBad = updatedEl != null && updatedEl !is JsonNull &&
                (updatedEl !is JsonPrimitive || !updatedEl.isString)
            val minVersionEl = entryObj["minVersion"]
            val minVersionBad = minVersionEl != null && minVersionEl !is JsonNull &&
                (minVersionEl !is JsonPrimitive ||
                    minVersionEl.intOrNull == null || minVersionEl.intOrNull!! < 0)
            when {
                name.isNullOrBlank() ->
                    invalid.add(InvalidEntry(label, "缺少名称"))
                url.isNullOrBlank() ->
                    invalid.add(InvalidEntry(label, "缺少链接"))
                !isHttpUrl(url) ->
                    invalid.add(InvalidEntry(label, "链接不是 http(s) 地址：$url"))
                descriptionBad ->
                    invalid.add(InvalidEntry(label, "描述不是字符串"))
                authorBad ->
                    invalid.add(InvalidEntry(label, "作者不是字符串"))
                updatedBad ->
                    invalid.add(InvalidEntry(label, "更新时间不是字符串"))
                minVersionBad ->
                    invalid.add(InvalidEntry(label, "最低版本不是非负整数"))
                else -> {
                    val description = descriptionEl?.let {
                        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                    }
                    val author = authorEl?.let {
                        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                    }
                    val updated = updatedEl?.let {
                        (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.contentOrNull
                    }
                    val minVersion = (minVersionEl as? JsonPrimitive)?.intOrNull ?: 1
                    valid.add(IndexEntry(name.trim(), url.trim(), description, minVersion, author, updated))
                }
            }
        }
        return ParseResult(valid, invalid)
    }

    fun isHttpUrl(url: String): Boolean {
        val u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) return false
        // Must have a host after the scheme — "https://" alone is not a URL.
        val afterScheme = u.substringAfter("://")
        return afterScheme.isNotBlank() && !afterScheme.startsWith("/")
    }

    /**
     * v1.8.0: does this preset need a newer app than the one
     * running? [warn] is true when the app's versionCode is below
     * the entry's minVersion — importing then may miss features the
     * preset uses. [message] (only when warn) is the warning text
     * the UI shows before importing.
     */
    data class MinVersionCheck(val warn: Boolean, val message: String?)

    fun minVersionCheck(entry: IndexEntry, appVersionCode: Int): MinVersionCheck =
        if (appVersionCode < entry.minVersion) {
            MinVersionCheck(
                true,
                "这个预设要求应用版本 v${entry.minVersion} 以上，当前是 v$appVersionCode，导入后可能缺少它用到的功能。",
            )
        } else {
            MinVersionCheck(false, null)
        }

    /**
     * v1.9.0: minVersion ENFORCEMENT — the block is now the
     * default, not just a warning. Importing a preset whose
     * minVersion exceeds the running app version is REFUSED unless
     * the user explicitly overrides via the existing [仍要导入]
     * path ([userOverride] = true). The override is RECORDED in
     * the result ([overrideRecorded]) and the UI surfaces it in
     * the import dialog + the success toast, so an overridden
     * import is never silent. When the versions are compatible
     * there is nothing to override and the result says so.
     */
    data class MinVersionEnforcement(
        /** May this import proceed (compatible, or overridden)? */
        val allowed: Boolean,
        /** Did this import need an explicit override to proceed? */
        val requiresOverride: Boolean,
        /** The block/warning message (null when compatible). */
        val message: String?,
        /** True only when the user overrode the block on this import. */
        val overrideRecorded: Boolean,
    )

    fun enforceMinVersion(
        entry: IndexEntry,
        appVersionCode: Int,
        userOverride: Boolean = false,
    ): MinVersionEnforcement {
        val check = minVersionCheck(entry, appVersionCode)
        if (!check.warn) {
            return MinVersionEnforcement(
                allowed = true, requiresOverride = false,
                message = null, overrideRecorded = false,
            )
        }
        return if (userOverride) {
            MinVersionEnforcement(
                allowed = true, requiresOverride = true,
                message = check.message, overrideRecorded = true,
            )
        } else {
            MinVersionEnforcement(
                allowed = false, requiresOverride = true,
                message = check.message, overrideRecorded = false,
            )
        }
    }
}
