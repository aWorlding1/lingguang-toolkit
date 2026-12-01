package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.ScheduledBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledBatchTest {

    @Test fun `disabled batch never runs`() {
        assertFalse(ScheduledBatch.shouldRun(false, false, true))
        assertFalse(ScheduledBatch.shouldRun(false, true, false))
    }

    @Test fun `metered network blocks the batch by default`() {
        assertFalse(ScheduledBatch.shouldRun(true, true, true))
    }

    @Test fun `metered network runs when the user allows it`() {
        assertTrue(ScheduledBatch.shouldRun(true, true, false))
    }

    @Test fun `unmetered network runs`() {
        assertTrue(ScheduledBatch.shouldRun(true, false, true))
    }

    @Test fun `only authors past their re-check interval are due`() {
        val now = 10_000_000L
        val authors = listOf(
            ScheduledBatch.AuthorDue("t1", now - 61 * 60_000L, 60), // 61 min ago, 60-min interval -> due
            ScheduledBatch.AuthorDue("t2", now - 30 * 60_000L, 60), // 30 min ago -> not due
            ScheduledBatch.AuthorDue("t3", now - 20 * 60_000L, 15), // 20 min ago, 15-min interval -> due
            ScheduledBatch.AuthorDue("t4", 0L, 60), // never checked -> due
        )
        assertEquals(listOf("t1", "t3", "t4"), ScheduledBatch.dueAuthors(authors, now).map { it.token })
    }

    @Test fun `interval below the 15 minute floor is clamped`() {
        val now = 10_000_000L
        val author = ScheduledBatch.AuthorDue("t1", now - 10 * 60_000L, 5)
        assertEquals(emptyList<ScheduledBatch.AuthorDue>(), ScheduledBatch.dueAuthors(listOf(author), now))
        val due = ScheduledBatch.AuthorDue("t2", now - 16 * 60_000L, 5)
        assertEquals(listOf("t2"), ScheduledBatch.dueAuthors(listOf(due), now).map { it.token })
    }

    @Test fun `initial delay points at the next occurrence of the chosen time`() {
        // 2026-11-29 01:00 local -> next 02:00 is 1h away.
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 29, 1, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        assertEquals(3_600_000L, ScheduledBatch.initialDelayMillis(cal.timeInMillis, 2, 0))
        // Same day 03:00 -> next 02:00 is 23h away.
        cal.set(java.util.Calendar.HOUR_OF_DAY, 3)
        assertEquals(23 * 3_600_000L, ScheduledBatch.initialDelayMillis(cal.timeInMillis, 2, 0))
    }

    @Test fun `charging requirement blocks the batch when not charging`() {
        assertFalse(ScheduledBatch.shouldRun(true, false, true, charging = false, requireCharging = true))
        assertTrue(ScheduledBatch.shouldRun(true, false, true, charging = true, requireCharging = true))
    }

    @Test fun `charging requirement off means charging state does not matter`() {
        assertTrue(ScheduledBatch.shouldRun(true, false, true, charging = false, requireCharging = false))
        assertTrue(ScheduledBatch.shouldRun(true, true, false, charging = false, requireCharging = false))
    }

    @Test fun `summary formats the one line`() {
        assertEquals("3 个新应用，2 个已打包，1 个失败", ScheduledBatch.formatSummary(3, 2, 1))
        assertEquals("0 个新应用，0 个已打包，0 个失败", ScheduledBatch.formatSummary(0, 0, 0))
        assertEquals("已检查 5 位作者，没有新应用", ScheduledBatch.formatSummaryEmpty(5))
        assertEquals("02:00", ScheduledBatch.timeLabel(2, 0))
        assertEquals("23:30", ScheduledBatch.timeLabel(23, 30))
    }
}
