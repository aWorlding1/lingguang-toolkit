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
 * Per-author failure history for the scheduled batch (v1.7.0) —
 * pure record + ordering, no Android APIs, so the rules are
 * unit-testable. The run-log viewer (ScheduledBatchLogActivity) shows
 * it as a "失败" section per author: consecutive failures, the last
 * error (with its cause), and the last failure time. The worker uses
 * it for the opt-in "下次先重试失败的作者" pass: at the next
 * scheduled run, authors that failed transiently are re-checked
 * FIRST (before the normal due-author pass) — permanent failures
 * (BatchRetry.isTransient == false) are never retried this way.
 *
 * The app module persists the whole history as one JSON file under
 * files/ (AuthorFailureHistoryStore) and updates it after every
 * scheduled-batch run; this object is the encode/decode/format so
 * the record format is unit-testable. A success resets the
 * consecutive-failure counter (the total stays, so a flaky author
 * still shows its history).
 */
object AuthorFailureHistory {

    data class AuthorRecord(
        val name: String,
        /** Consecutive failures (reset to 0 on a success). */
        val consecutiveFailures: Int,
        /** Failures ever recorded for this author. */
        val totalFailures: Int,
        /** The last failure's message (with its cause), or "" when never failed. */
        val lastError: String,
        /** When the last failure happened (epoch millis, 0 = never). */
        val lastFailureMillis: Long,
        /** When the last success happened (epoch millis, 0 = never). */
        val lastSuccessMillis: Long,
    ) {
        val hasFailures: Boolean get() = consecutiveFailures > 0
        /** Worth an early retry: failed, and the last error looks transient. */
        val retryable: Boolean get() = hasFailures && BatchRetry.isTransient(lastError)
    }

    data class History(
        val authors: Map<String, AuthorRecord>,
    ) {
        fun recordFor(name: String): AuthorRecord? = authors[name]
        val failingAuthors: List<AuthorRecord>
            get() = authors.values.filter { it.hasFailures }.sortedByDescending { it.consecutiveFailures }
    }

    fun empty(): History = History(emptyMap())

    /**
     * Record one run's outcome for one author. [error] is null on a
     * success (check ran, new apps or not) and the failure message
     * (with its cause) on a failure. [nowMillis] is the run time.
     */
    fun record(history: History, name: String, error: String?, nowMillis: Long): History {
        val prev = history.authors[name]
        val next = if (error == null) {
            AuthorRecord(
                name = name,
                consecutiveFailures = 0,
                totalFailures = prev?.totalFailures ?: 0,
                lastError = prev?.lastError ?: "",
                lastFailureMillis = prev?.lastFailureMillis ?: 0L,
                lastSuccessMillis = nowMillis,
            )
        } else {
            AuthorRecord(
                name = name,
                consecutiveFailures = (prev?.consecutiveFailures ?: 0) + 1,
                totalFailures = (prev?.totalFailures ?: 0) + 1,
                lastError = error,
                lastFailureMillis = nowMillis,
                lastSuccessMillis = prev?.lastSuccessMillis ?: 0L,
            )
        }
        return History(history.authors + (name to next))
    }

    /**
     * Order a due-author list so retryable authors (transient
     * failures, most consecutive failures first) come before the
     * rest; the rest keep their input order. [names] are the
     * authors' display names (the same keys [record] was called
     * with). Permanent failures never move up — they fail fast and
     * retrying them only burns the backoff.
     */
    fun failedFirstOrder(names: List<String>, history: History): List<String> {
        val retryable = names.filter { history.recordFor(it)?.retryable == true }
            .sortedByDescending { history.recordFor(it)!!.consecutiveFailures }
        val rest = names.filter { it !in retryable.toSet() }
        return retryable + rest
    }

    /**
     * Authors that JUST crossed the failure threshold (v1.8.0) —
     * consecutive failures in [after] >= [threshold] while in
     * [before] they were < [threshold] (a missing record counts as
     * 0). Sorted by name. This gives exactly one alert per author
     * per streak: a streak always passes through the threshold
     * exactly once (consecutive increments by 1 per run; a success
     * resets it to 0), so the worker can notify on exactly these
     * authors and never spam the same streak twice.
     */
    fun newlyAtThreshold(
        before: History,
        after: History,
        threshold: Int = 3,
    ): List<AuthorRecord> =
        after.authors.values
            .filter { rec ->
                rec.consecutiveFailures >= threshold &&
                    (before.recordFor(rec.name)?.consecutiveFailures ?: 0) < threshold
            }
            .sortedBy { it.name }

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun encode(history: History): String {
        val obj = buildJsonObject {
            put("authors", JsonArray(history.authors.values.sortedBy { it.name }.map { a ->
                buildJsonObject {
                    put("name", a.name)
                    put("consecutiveFailures", a.consecutiveFailures)
                    put("totalFailures", a.totalFailures)
                    put("lastError", a.lastError)
                    put("lastFailureMillis", a.lastFailureMillis)
                    put("lastSuccessMillis", a.lastSuccessMillis)
                }
            }))
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    fun decode(text: String): History? = runCatching {
        val obj = json.parseToJsonElement(text).jsonObject
        val authors = obj["authors"]?.jsonArray?.mapNotNull { el ->
            val o = el.jsonObject
            val name = o["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            name to AuthorRecord(
                name = name,
                consecutiveFailures = o["consecutiveFailures"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                totalFailures = o["totalFailures"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0,
                lastError = o["lastError"]?.jsonPrimitive?.contentOrNull ?: "",
                lastFailureMillis = o["lastFailureMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
                lastSuccessMillis = o["lastSuccessMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }?.toMap() ?: return null
        History(authors)
    }.getOrNull()

    /** The "失败" dashboard section for the run-log viewer. */
    fun formatText(history: History): String = buildString {
        val failing = history.failingAuthors
        if (failing.isEmpty()) {
            appendLine("失败：没有连续失败的作者。")
            return@buildString
        }
        appendLine("失败（${failing.size} 位作者连续失败）：")
        for (a in failing) {
            val time = if (a.lastFailureMillis == 0L) "未知时间" else
                java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US)
                    .format(java.util.Date(a.lastFailureMillis))
            appendLine("· ${a.name}：连续失败 ${a.consecutiveFailures} 次（累计 ${a.totalFailures} 次），上次 $time")
            appendLine("  最后一次错误：${a.lastError}")
            if (!a.retryable) appendLine("  （永久性失败，下次定时运行不会优先重试）")
        }
    }

    /**
     * Weekly digest (v1.9.0) — one notification per week
     * summarising the authors STILL failing, with counts. Null when
     * there is nothing to report (no author is currently failing),
     * so the digest worker stays silent instead of pushing an
     * empty "all clear" every week.
     */
    fun formatDigestText(history: History): String? {
        val failing = history.failingAuthors
        if (failing.isEmpty()) return null
        return buildString {
            appendLine("本周仍在失败的作者（${failing.size} 位）：")
            for (a in failing) {
                appendLine("· ${a.name}：连续失败 ${a.consecutiveFailures} 次（累计 ${a.totalFailures} 次）")
                appendLine("  最后一次错误：${a.lastError}")
            }
        }.trimEnd()
    }
}
