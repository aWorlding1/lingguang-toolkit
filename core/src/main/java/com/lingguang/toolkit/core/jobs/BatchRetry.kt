package com.lingguang.toolkit.core.jobs

/**
 * Scheduled-batch retry (v1.6.0) — pure selection + backoff, no
 * Android APIs, so the rules are unit-testable.
 *
 * "仅重试失败的": given a run log, produce the retry job list —
 * ONLY the authors/apps that failed in that run. Successes are
 * never re-run (a packaged app is not packaged again, an author
 * whose check succeeded is not re-checked).
 *
 * Per-author retry with backoff inside the worker: 2 retries,
 * exponential backoff (30s then 2min) when an author's re-check /
 * extract fails transiently (network error, 5xx, timeout). A
 * permanent failure (HTTP 4xx, bad link / malformed token) fails
 * fast without retries — retrying it only burns the backoff.
 * The retry attempts are recorded in the run log
 * (AuthorCheck.attempts).
 */
object BatchRetry {

    /** Authors/apps to re-run from a failed run. */
    data class RetryJob(
        /** Author token to re-check (null when this is a single app retry). */
        val authorToken: String?,
        /** Display name for the log. */
        val displayName: String,
        /** Share URL to re-extract+package (null when this is an author re-check). */
        val shareUrl: String?,
        /** Why it failed in the original run (shown in the retry log). */
        val originalReason: String,
    )

    /**
     * Select the retry jobs for [record]: every author whose check
     * failed (error != null) and every app failure that is NOT
     * already covered by a failed author check (its app would be
     * re-found by the author's re-check). Successes never appear.
     */
    fun retryJobs(record: ScheduledBatchRunLog.RunRecord): List<RetryJob> {
        val jobs = ArrayList<RetryJob>()
        val failedAuthorNames = HashSet<String>()
        for (a in record.authorsChecked) {
            if (a.error != null) {
                failedAuthorNames.add(a.name)
                val token = a.token.takeIf { it.isNotBlank() }
                jobs.add(
                    RetryJob(
                        authorToken = token,
                        displayName = a.name,
                        shareUrl = null,
                        originalReason = a.error,
                    ),
                )
            }
        }
        for (f in record.failed) {
            // An app failure under a failed author is covered by that
            // author's re-check; a standalone app failure retries alone.
            if (f.appName in failedAuthorNames) continue
            val url = f.shareUrl?.takeIf { it.isNotBlank() }
            jobs.add(
                RetryJob(
                    authorToken = null,
                    displayName = f.appName,
                    shareUrl = url,
                    originalReason = f.reason,
                ),
            )
        }
        return jobs
    }

    /** Backoff before retry attempt [attempt] (1-based): 30s, then 2min. */
    fun backoffMillis(attempt: Int): Long = when (attempt) {
        1 -> 30_000L
        else -> 120_000L
    }

    /** Max retries per author (2 retries = 3 attempts total). */
    const val MAX_RETRIES = 2

    /**
     * Is this failure transient (worth retrying with backoff)?
     * Permanent failures fail fast: HTTP 4xx, a malformed share link
     * / token, or an explicit "not found". Everything else (network
     * I/O errors, timeouts, HTTP 5xx, unknown) is treated as
     * transient — the worker retries it, and the run log records
     * the attempts.
     */
    fun isTransient(message: String?): Boolean {
        val m = message ?: return true
        val lower = m.lowercase()
        // HTTP 4xx status codes in the message.
        if (Regex("http\\s+40[0-9]|\\b40[0-9]\\b").containsMatchIn(lower)) return false
        if (lower.contains("404") || lower.contains("not found")) return false
        if (lower.contains("分享链接解析失败") || lower.contains("bad link") ||
            lower.contains("malformed") || lower.contains("invalid token") ||
            lower.contains("share_content_invalid")
        ) return false
        return true
    }
}
