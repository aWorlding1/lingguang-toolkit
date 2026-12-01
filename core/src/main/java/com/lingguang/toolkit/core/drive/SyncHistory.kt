package com.lingguang.toolkit.core.drive

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Sync history (v1.6.0) — the pure record for the sync-history view.
 * One event per sync (manual or auto): when it ran, which files
 * changed, in which direction (up/down), plus merges applied and
 * conflicts deferred to the manual screen. The app module stores the
 * last 50 events as JSON in filesDir (SyncHistoryStore); this object
 * is the encode/decode/format so the record format is unit-testable.
 */
object SyncHistory {

    data class FileChange(
        /** Relative path inside the backup set, e.g. "bundles/x_33/index.html". */
        val path: String,
        /** "up" (uploaded to Drive) or "down" (downloaded from Drive). */
        val direction: String,
        val size: Long,
    )

    data class Event(
        val startedMillis: Long,
        /** "manual" or "auto" (auto-sync after a job). */
        val trigger: String,
        val changes: List<FileChange>,
        /** Files merged by the auto-merge (newer-mtime wins). */
        val merged: List<String>,
        /** Conflicts the auto-merge could not resolve (manual screen). */
        val deferredConflicts: List<String>,
        /** Deletions seen but never auto-applied. */
        val skippedDeletions: List<String>,
        val ok: Boolean,
        val message: String,
    ) {
        val uploadedCount: Int get() = changes.count { it.direction == "up" }
        val downloadedCount: Int get() = changes.count { it.direction == "down" }

        /** One line for the history list. */
        fun summaryLine(): String {
            val time = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(startedMillis))
            val triggerText = if (trigger == "auto") "自动" else "手动"
            val parts = ArrayList<String>()
            parts.add("上传 $uploadedCount")
            parts.add("下载 $downloadedCount")
            if (merged.isNotEmpty()) parts.add("合并 ${merged.size}")
            if (deferredConflicts.isNotEmpty()) parts.add("待处理冲突 ${deferredConflicts.size}")
            if (skippedDeletions.isNotEmpty()) parts.add("未删除 ${skippedDeletions.size}")
            return "$time · $triggerText · ${parts.joinToString(" · ")}" +
                if (ok) "" else " · 失败"
        }
    }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun encode(event: Event): String {
        val obj = buildJsonObject {
            put("startedMillis", event.startedMillis)
            put("trigger", event.trigger)
            put("changes", JsonArray(event.changes.map { c ->
                buildJsonObject {
                    put("path", c.path)
                    put("direction", c.direction)
                    put("size", c.size)
                }
            }))
            put("merged", JsonArray(event.merged.map { JsonPrimitive(it) }))
            put("deferredConflicts", JsonArray(event.deferredConflicts.map { JsonPrimitive(it) }))
            put("skippedDeletions", JsonArray(event.skippedDeletions.map { JsonPrimitive(it) }))
            put("ok", event.ok)
            put("message", event.message)
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun decode(text: String): Event? = runCatching {
        val obj = json.parseToJsonElement(text).jsonObject
        Event(
            startedMillis = obj["startedMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            trigger = obj["trigger"]?.jsonPrimitive?.contentOrNull ?: "manual",
            changes = obj["changes"]?.jsonArray?.mapNotNull { el ->
                val o = el.jsonObject
                FileChange(
                    path = o["path"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    direction = o["direction"]?.jsonPrimitive?.contentOrNull ?: "up",
                    size = o["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            } ?: emptyList(),
            merged = obj["merged"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            deferredConflicts = obj["deferredConflicts"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            skippedDeletions = obj["skippedDeletions"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            ok = obj["ok"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true,
            message = obj["message"]?.jsonPrimitive?.contentOrNull ?: "",
        )
    }.getOrNull()

    /** Full human-readable text for one event (history detail + share). */
    fun formatText(event: Event): String = buildString {
        appendLine("Drive 同步记录")
        appendLine("时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date(event.startedMillis))}")
        appendLine("触发：${if (event.trigger == "auto") "自动（任务完成后）" else "手动"}")
        appendLine("结果：${event.message}")
        appendLine()
        appendLine("上传（${event.uploadedCount} 个）：")
        val ups = event.changes.filter { it.direction == "up" }
        if (ups.isEmpty()) appendLine("（无）")
        for (c in ups) appendLine("· ${c.path}（${c.size} B）")
        appendLine()
        appendLine("下载（${event.downloadedCount} 个）：")
        val downs = event.changes.filter { it.direction == "down" }
        if (downs.isEmpty()) appendLine("（无）")
        for (c in downs) appendLine("· ${c.path}（${c.size} B）")
        if (event.merged.isNotEmpty()) {
            appendLine()
            appendLine("自动合并（${event.merged.size} 个，较新的文件胜出）：")
            for (p in event.merged) appendLine("· $p")
        }
        if (event.deferredConflicts.isNotEmpty()) {
            appendLine()
            appendLine("待处理冲突（${event.deferredConflicts.size} 个，需在同步屏手动处理）：")
            for (p in event.deferredConflicts) appendLine("· $p")
        }
        if (event.skippedDeletions.isNotEmpty()) {
            appendLine()
            appendLine("未自动删除（${event.skippedDeletions.size} 个，一边删了、另一边保留）：")
            for (p in event.skippedDeletions) appendLine("· $p")
        }
    }

    /** All events as one shareable text (newest first). */
    fun formatAllText(events: List<Event>): String = buildString {
        appendLine("Drive 同步历史（共 ${events.size} 次）")
        appendLine()
        for (e in events) {
            appendLine(e.summaryLine())
            appendLine("  ${e.message}")
        }
    }
}
