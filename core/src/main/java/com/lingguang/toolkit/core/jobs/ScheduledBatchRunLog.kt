package com.lingguang.toolkit.core.jobs

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Per-run detail log for the scheduled batch (v1.5.0) — pure
 * build/parse/format, no Android APIs, so the record format is
 * unit-testable. The worker writes one record per run (see
 * ScheduledBatchLogStore in the app module, which keeps the last 20
 * runs as <startedMillis>.json under files/scheduled-batch-logs/).
 *
 * A record says, per run: when it started/ended and how long it took,
 * whether it was the scheduled run or a manual 立即运行， which authors
 * were checked (and which of their apps were new, or why the check
 * failed), which apps were packaged, and which failed and why. The
 * one-line [RunRecord.summaryLine] carries the counts (checked /
 * new / packaged / failed) for the list screen.
 */
object ScheduledBatchRunLog {

    /** One author checked in this run. */
    data class AuthorCheck(
        /** Author display name (nickname, or the profile token). */
        val name: String,
        /** Names of the new apps found for this author. */
        val newApps: List<String>,
        /** Non-null when the author's re-check itself failed. */
        val error: String? = null,
        /**
         * v1.6.0: the author's profile token (for "仅重试失败的" —
         * a retry re-checks this author). Empty in pre-1.6.0 logs.
         */
        val token: String = "",
        /**
         * v1.6.0: how many attempts the check took (1 = no retry;
         * >1 = the per-author backoff retries ran).
         */
        val attempts: Int = 1,
    )

    /** One app that failed to extract or package, with the reason. */
    data class AppFailure(
        val appName: String,
        val reason: String,
        /**
         * v1.6.0: the share URL to re-run for "仅重试失败的"
         * (null when the failure had no single URL, e.g. an author
         * check failure — the author re-check covers it instead).
         */
        val shareUrl: String? = null,
    )

    data class RunRecord(
        val startedMillis: Long,
        val endedMillis: Long,
        /** "scheduled" (the daily WorkManager run) or "manual" （立即运行）. */
        val trigger: String,
        val authorsChecked: List<AuthorCheck>,
        /** Names of the apps that packaged successfully. */
        val packaged: List<String>,
        val failed: List<AppFailure>,
    ) {
        val durationMillis: Long get() = (endedMillis - startedMillis).coerceAtLeast(0L)
        val newAppCount: Int get() = authorsChecked.sumOf { it.newApps.size }
        val checkedAuthorCount: Int get() = authorsChecked.size

        /** "02:00 · 定时 · 检查 3 位作者 · 2 个新应用 · 2 个已打包 · 1 个失败 · 用时 45 秒". */
        fun summaryLine(): String {
            val time = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(startedMillis))
            val triggerText = if (trigger == "manual") "手动" else "定时"
            val seconds = durationMillis / 1000
            val durationText = if (seconds < 60) "$seconds 秒" else "${seconds / 60} 分 ${seconds % 60} 秒"
            return "$time · $triggerText · 检查 $checkedAuthorCount 位作者 · " +
                "$newAppCount 个新应用 · ${packaged.size} 个已打包 · ${failed.size} 个失败 · 用时 $durationText"
        }
    }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun encode(record: RunRecord): String {
        val obj = buildJsonObject {
            put("startedMillis", record.startedMillis)
            put("endedMillis", record.endedMillis)
            put("trigger", record.trigger)
            put("authorsChecked", JsonArray(record.authorsChecked.map { a ->
                buildJsonObject {
                    put("name", a.name)
                    put("newApps", JsonArray(a.newApps.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                    a.error?.let { put("error", it) }
                    if (a.token.isNotBlank()) put("token", a.token)
                    if (a.attempts > 1) put("attempts", a.attempts)
                }
            }))
            put("packaged", JsonArray(record.packaged.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            put("failed", JsonArray(record.failed.map { f ->
                buildJsonObject {
                    put("appName", f.appName)
                    put("reason", f.reason)
                    f.shareUrl?.let { put("shareUrl", it) }
                }
            }))
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun decode(text: String): RunRecord? = runCatching {
        val obj = json.parseToJsonElement(text).jsonObject
        RunRecord(
            startedMillis = obj["startedMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            endedMillis = obj["endedMillis"]?.jsonPrimitive?.longOrNull ?: return null,
            trigger = obj["trigger"]?.jsonPrimitive?.contentOrNull ?: "scheduled",
            authorsChecked = obj["authorsChecked"]?.jsonArray?.mapNotNull { el ->
                val o = el.jsonObject
                AuthorCheck(
                    name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    newApps = o["newApps"]?.jsonArray
                        ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
                    error = o["error"]?.jsonPrimitive?.contentOrNull,
                    token = o["token"]?.jsonPrimitive?.contentOrNull ?: "",
                    attempts = o["attempts"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?.coerceAtLeast(1) ?: 1,
                )
            } ?: emptyList(),
            packaged = obj["packaged"]?.jsonArray
                ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
            failed = obj["failed"]?.jsonArray?.mapNotNull { el ->
                val o = el.jsonObject
                AppFailure(
                    appName = o["appName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null,
                    reason = o["reason"]?.jsonPrimitive?.contentOrNull ?: "",
                    shareUrl = o["shareUrl"]?.jsonPrimitive?.contentOrNull,
                )
            } ?: emptyList(),
        )
    }.getOrNull()

    /** Full human-readable text for one run (list screen detail + share). */
    fun formatText(record: RunRecord): String = buildString {
        appendLine("定时批量运行记录")
        appendLine("开始：${formatTime(record.startedMillis)}")
        appendLine("结束：${formatTime(record.endedMillis)}")
        appendLine("触发：${if (record.trigger == "manual") "手动（立即运行）" else "定时"}")
        appendLine("用时：${record.durationMillis / 1000} 秒")
        appendLine(record.summaryLine())
        appendLine()
        appendLine("检查的作者（${record.checkedAuthorCount} 位）：")
        if (record.authorsChecked.isEmpty()) {
            appendLine("（没有到期的作者）")
        }
        for (a in record.authorsChecked) {
            val attemptsText = if (a.attempts > 1) "（尝试 ${a.attempts} 次）" else ""
            when {
                a.error != null -> appendLine("· ${a.name}：检查失败——${a.error}$attemptsText")
                a.newApps.isEmpty() -> appendLine("· ${a.name}：没有新应用$attemptsText")
                else -> appendLine("· ${a.name}：新应用 ${a.newApps.joinToString("、")}$attemptsText")
            }
        }
        appendLine()
        appendLine("已打包（${record.packaged.size} 个）：")
        if (record.packaged.isEmpty()) appendLine("（无）")
        for (name in record.packaged) appendLine("· $name")
        appendLine()
        appendLine("失败（${record.failed.size} 个）：")
        if (record.failed.isEmpty()) appendLine("（无）")
        for (f in record.failed) appendLine("· ${f.appName}：${f.reason}")
    }

    private fun formatTime(millis: Long): String =
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US)
            .format(java.util.Date(millis))
}
