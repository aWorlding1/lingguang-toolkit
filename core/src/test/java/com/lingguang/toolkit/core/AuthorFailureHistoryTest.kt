package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.AuthorFailureHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthorFailureHistoryTest {

    @Test fun `consecutive failures count up and a success resets them`() {
        var h = AuthorFailureHistory.empty()
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 1000L)
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 2000L)
        var rec = h.recordFor("作者A")!!
        assertEquals(2, rec.consecutiveFailures)
        assertEquals(2, rec.totalFailures)
        assertEquals("网络错误：timeout", rec.lastError)
        assertEquals(2000L, rec.lastFailureMillis)
        h = AuthorFailureHistory.record(h, "作者A", null, 3000L)
        rec = h.recordFor("作者A")!!
        assertEquals(0, rec.consecutiveFailures)
        assertEquals(2, rec.totalFailures)
        assertEquals(3000L, rec.lastSuccessMillis)
        assertFalse(rec.hasFailures)
    }

    @Test fun `encode decode round-trips`() {
        var h = AuthorFailureHistory.empty()
        h = AuthorFailureHistory.record(h, "作者A", "HTTP 500", 1000L)
        h = AuthorFailureHistory.record(h, "作者B", null, 2000L)
        val back = AuthorFailureHistory.decode(AuthorFailureHistory.encode(h))!!
        assertEquals(h, back)
        assertEquals("HTTP 500", back.recordFor("作者A")!!.lastError)
        assertEquals(2000L, back.recordFor("作者B")!!.lastSuccessMillis)
    }

    @Test fun `decode rejects garbage`() {
        assertEquals(null, AuthorFailureHistory.decode("not json"))
        assertEquals(null, AuthorFailureHistory.decode("""{"nope": 1}"""))
    }

    @Test fun `failedFirstOrder puts transient failures first most failures first`() {
        var h = AuthorFailureHistory.empty()
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 1000L)
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 2000L)
        h = AuthorFailureHistory.record(h, "作者B", "网络错误：timeout", 1000L)
        h = AuthorFailureHistory.record(h, "作者C", "HTTP 404", 1000L)
        h = AuthorFailureHistory.record(h, "作者D", null, 1000L)
        // A (2 transient failures) and B (1 transient) first, most
        // failures first; C is permanent (404) so it stays in place;
        // D never failed.
        assertEquals(
            listOf("作者A", "作者B", "作者C", "作者D"),
            AuthorFailureHistory.failedFirstOrder(listOf("作者C", "作者D", "作者B", "作者A"), h),
        )
    }

    @Test fun `permanent failures are not retryable`() {
        var h = AuthorFailureHistory.empty()
        h = AuthorFailureHistory.record(h, "作者C", "HTTP 404：not found", 1000L)
        val rec = h.recordFor("作者C")!!
        assertTrue(rec.hasFailures)
        assertFalse(rec.retryable)
    }

    @Test fun `formatText lists failing authors with count error and time`() {        var h = AuthorFailureHistory.empty()
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 1_770_000_000_000L)
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 1_770_000_100_000L)
        val text = AuthorFailureHistory.formatText(h)
        assertTrue(text.contains("作者A"))
        assertTrue(text.contains("连续失败 2 次"))
        assertTrue(text.contains("网络错误：timeout"))
        // No failing authors → the empty line.
        assertTrue(AuthorFailureHistory.formatText(AuthorFailureHistory.empty()).contains("没有连续失败"))
    }

    // --- newlyAtThreshold (v1.8.0): exactly one alert per author per streak ---

    private fun historyWithFailures(name: String, count: Int): AuthorFailureHistory.History {
        var h = AuthorFailureHistory.empty()
        repeat(count) { i ->
            h = AuthorFailureHistory.record(h, name, "网络错误：timeout", 1000L + i)
        }
        return h
    }

    @Test fun `newlyAtThreshold alerts when crossing 2 to 3`() {
        val before = historyWithFailures("作者A", 2)
        val after = AuthorFailureHistory.record(before, "作者A", "网络错误：timeout", 4000L)
        assertEquals(listOf("作者A"), AuthorFailureHistory.newlyAtThreshold(before, after).map { it.name })
    }

    @Test fun `newlyAtThreshold does not alert from 3 to 4`() {
        val before = historyWithFailures("作者A", 3)
        val after = AuthorFailureHistory.record(before, "作者A", "网络错误：timeout", 5000L)
        assertTrue(AuthorFailureHistory.newlyAtThreshold(before, after).isEmpty())
    }

    @Test fun `newlyAtThreshold alerts a fresh author reaching 3`() {
        val before = AuthorFailureHistory.empty()
        val after = historyWithFailures("作者B", 3)
        assertEquals(listOf("作者B"), AuthorFailureHistory.newlyAtThreshold(before, after).map { it.name })
    }

    @Test fun `newlyAtThreshold alerts again after a success reset and re-reaching 3`() {
        var h = historyWithFailures("作者A", 3)
        h = AuthorFailureHistory.record(h, "作者A", null, 5000L) // success resets the streak
        val before = h
        repeat(2) { i -> h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 6000L + i) }
        assertTrue(AuthorFailureHistory.newlyAtThreshold(before, h).isEmpty())
        h = AuthorFailureHistory.record(h, "作者A", "网络错误：timeout", 8000L)
        assertEquals(listOf("作者A"), AuthorFailureHistory.newlyAtThreshold(before, h).map { it.name })
    }

    @Test fun `newlyAtThreshold does not alert below the threshold`() {
        val before = historyWithFailures("作者A", 1)
        val after = AuthorFailureHistory.record(before, "作者A", "网络错误：timeout", 3000L)
        assertTrue(AuthorFailureHistory.newlyAtThreshold(before, after).isEmpty())
    }

    @Test fun `newlyAtThreshold respects the threshold parameter`() {
        val before = historyWithFailures("作者A", 1)
        val after = AuthorFailureHistory.record(before, "作者A", "网络错误：timeout", 3000L)
        assertEquals(listOf("作者A"), AuthorFailureHistory.newlyAtThreshold(before, after, threshold = 2).map { it.name })
        // …and a 2→3 crossing does not alert at threshold 4.
        val before3 = historyWithFailures("作者A", 2)
        val after3 = AuthorFailureHistory.record(before3, "作者A", "网络错误：timeout", 4000L)
        assertTrue(AuthorFailureHistory.newlyAtThreshold(before3, after3, threshold = 4).isEmpty())
    }

    @Test fun `newlyAtThreshold is sorted by name`() {
        val before = AuthorFailureHistory.empty()
        var after = historyWithFailures("作者B", 3)
        after = AuthorFailureHistory.record(after, "作者A", "网络错误：timeout", 1000L)
        after = AuthorFailureHistory.record(after, "作者A", "网络错误：timeout", 2000L)
        after = AuthorFailureHistory.record(after, "作者A", "网络错误：timeout", 3000L)
        assertEquals(
            listOf("作者A", "作者B"),
            AuthorFailureHistory.newlyAtThreshold(before, after).map { it.name },
        )
    }
}
