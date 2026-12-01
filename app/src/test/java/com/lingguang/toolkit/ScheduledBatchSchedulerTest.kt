package com.lingguang.toolkit

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import com.lingguang.toolkit.core.jobs.ScheduledBatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for the v1.10.0 batch-time fix (v1.11.0 hardening):
 * ScheduledBatchScheduler.schedule must enqueue with REPLACE, not
 * UPDATE — UPDATE keeps the existing periodic work's schedule anchor,
 * so a changed batch time silently kept the OLD time. The policy
 * lived inside schedule(), which calls WorkManager directly and is
 * unobservable on the JVM; the decision is now the pure
 * buildSchedule, proved here.
 *
 * Honest scope: this proves the decision passed to WorkManager (the
 * policy, the unique name, the initial delay to the chosen time).
 * The enqueue call itself still can't be observed in a unit test.
 */
class ScheduledBatchSchedulerTest {

    private fun constraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    @Test fun `schedule uses REPLACE so a changed batch time takes effect`() {
        // A fixed "now": 2026-11-30 07:00:00 local.
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 30, 7, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val s = ScheduledBatchScheduler.buildSchedule(2, 0, now, constraints())
        assertEquals(ExistingPeriodicWorkPolicy.REPLACE, s.policy)
        assertEquals("scheduled-batch", s.uniqueName)
        // 02:00 is already past at 07:00, so the next run is tomorrow
        // 02:00 — 19 hours away.
        assertEquals(19L * 60 * 60 * 1000, s.initialDelayMillis)
        assertEquals(ScheduledBatch.initialDelayMillis(now, 2, 0), s.initialDelayMillis)
    }

    @Test fun `schedule anchors to a later time today`() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.NOVEMBER, 30, 7, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = cal.timeInMillis
        val s = ScheduledBatchScheduler.buildSchedule(9, 30, now, constraints())
        assertEquals(ExistingPeriodicWorkPolicy.REPLACE, s.policy)
        assertEquals((2L * 60 + 30) * 60 * 1000, s.initialDelayMillis)
    }

    @Test fun `the built request is a periodic request with the batch tag`() {
        val s = ScheduledBatchScheduler.buildSchedule(
            2, 0, System.currentTimeMillis(), constraints(),
        )
        // The 24 h interval is fixed by the builder call itself (it
        // throws below WorkManager's 15-minute floor); what the test
        // pins is that the request is a PeriodicWorkRequest carrying
        // the scheduled-batch tag. (WorkSpec's interval is internal
        // to androidx.work and not observable from app code.)
        assertTrue(s.request is androidx.work.PeriodicWorkRequest)
        assertTrue(s.request.tags.contains("scheduled-batch"))
    }
}
