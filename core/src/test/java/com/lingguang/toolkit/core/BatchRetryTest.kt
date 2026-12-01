package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.BatchRetry
import com.lingguang.toolkit.core.jobs.ScheduledBatchRunLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchRetryTest {

    private fun record() = ScheduledBatchRunLog.RunRecord(
        startedMillis = 1_000L,
        endedMillis = 2_000L,
        trigger = "scheduled",
        authorsChecked = listOf(
            ScheduledBatchRunLog.AuthorCheck("好作者", listOf("新应用A"), token = "USER_PROFILE-good"),
            ScheduledBatchRunLog.AuthorCheck("坏作者", emptyList(), error = "timeout", token = "USER_PROFILE-bad"),
            ScheduledBatchRunLog.AuthorCheck("也坏", emptyList(), error = "HTTP 500", token = ""),
        ),
        packaged = listOf("新应用A"),
        failed = listOf(
            ScheduledBatchRunLog.AppFailure("坏作者", "作者主页拉取失败：timeout"),
            ScheduledBatchRunLog.AppFailure("旧应用", "打包失败", shareUrl = "https://www.lingguang.com/share/abc123"),
        ),
    )

    @Test fun `retry selects only failed authors and failed apps`() {
        val jobs = BatchRetry.retryJobs(record())
        // 2 failed authors + 1 standalone failed app. The "坏作者"
        // app failure is covered by that author's re-check.
        assertEquals(3, jobs.size)
        assertTrue(jobs.any { it.authorToken == "USER_PROFILE-bad" })
        assertTrue(jobs.any { it.displayName == "也坏" })
        assertTrue(jobs.any { it.shareUrl == "https://www.lingguang.com/share/abc123" })
        // Successes are never re-run.
        assertFalse(jobs.any { it.displayName == "好作者" || it.displayName == "新应用A" })
    }

    @Test fun `retry of a clean run is empty`() {
        val clean = ScheduledBatchRunLog.RunRecord(
            startedMillis = 1_000L, endedMillis = 2_000L, trigger = "scheduled",
            authorsChecked = listOf(ScheduledBatchRunLog.AuthorCheck("好作者", listOf("新应用A"))),
            packaged = listOf("新应用A"), failed = emptyList(),
        )
        assertTrue(BatchRetry.retryJobs(clean).isEmpty())
    }

    @Test fun `backoff is 30s then 2min`() {
        assertEquals(30_000L, BatchRetry.backoffMillis(1))
        assertEquals(120_000L, BatchRetry.backoffMillis(2))
        assertEquals(120_000L, BatchRetry.backoffMillis(3))
        assertEquals(2, BatchRetry.MAX_RETRIES)
    }

    @Test fun `transient vs permanent classification`() {
        assertTrue(BatchRetry.isTransient("timeout"))
        assertTrue(BatchRetry.isTransient("HTTP 500"))
        assertTrue(BatchRetry.isTransient("Connection reset"))
        assertTrue(BatchRetry.isTransient(null))
        assertFalse(BatchRetry.isTransient("HTTP 404"))
        assertFalse(BatchRetry.isTransient("HTTP 403 Forbidden"))
        assertFalse(BatchRetry.isTransient("分享链接解析失败"))
        assertFalse(BatchRetry.isTransient("SHARE_CONTENT_INVALID"))
    }
}
