package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.AuthorFailureHistory
import com.lingguang.toolkit.core.jobs.FailureAlertAck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Failure alerts v2 (v1.9.0): acknowledge ("知道了") silences a
 * streak for good; snooze ("稍后提醒") buys exactly one re-alert on
 * the next run if the author is still failing; the weekly digest
 * summarises the authors still failing — and stays silent when
 * there is nothing to report.
 */
class FailureAlertAckTest {

    private fun historyWith(vararg pairs: Pair<String, Int>): AuthorFailureHistory.History {
        var h = AuthorFailureHistory.empty()
        for ((name, consecutive) in pairs) {
            repeat(consecutive) { h = AuthorFailureHistory.record(h, name, "boom", 1_000L) }
        }
        return h
    }

    @Test fun `fresh crossing alerts`() {
        val state = FailureAlertAck.empty()
        assertTrue(FailureAlertAck.shouldAlert("A", 3, 3, newlyCrossed = true, state))
    }

    @Test fun `same streak does not re-alert`() {
        val state = FailureAlertAck.empty()
        assertFalse(FailureAlertAck.shouldAlert("A", 4, 3, newlyCrossed = false, state))
    }

    @Test fun `acknowledged streak never alerts again`() {
        var state = FailureAlertAck.empty()
        state = FailureAlertAck.acknowledge(state, "A", 3)
        // Even a recomputed "fresh crossing" (e.g. threshold lowered
        // from 3 to 2, so the streak looks newly-crossed again) stays silent.
        assertFalse(FailureAlertAck.shouldAlert("A", 3, 2, newlyCrossed = true, state))
        assertFalse(FailureAlertAck.shouldAlert("A", 4, 3, newlyCrossed = false, state))
        // …but a NEW streak (success reset the counter, then it
        // climbed past the threshold again) alerts again.
        assertTrue(FailureAlertAck.shouldAlert("A", 5, 3, newlyCrossed = true, state))
    }

    @Test fun `acknowledge clears a pending snooze`() {
        var state = FailureAlertAck.empty()
        state = FailureAlertAck.snooze(state, "A")
        state = FailureAlertAck.acknowledge(state, "A", 3)
        assertFalse("A" in state.snoozed)
        assertFalse(FailureAlertAck.shouldAlert("A", 3, 3, newlyCrossed = false, state))
    }

    @Test fun `snoozed author re-alerts next run only if still failing`() {
        val state = FailureAlertAck.snooze(FailureAlertAck.empty(), "A")
        assertTrue(FailureAlertAck.shouldAlert("A", 3, 3, newlyCrossed = false, state))
        assertTrue(FailureAlertAck.shouldAlert("A", 5, 3, newlyCrossed = false, state))
        // Recovered (below threshold) → the snooze silently lapses.
        assertFalse(FailureAlertAck.shouldAlert("A", 2, 3, newlyCrossed = false, state))
        assertFalse(FailureAlertAck.shouldAlert("A", 0, 3, newlyCrossed = false, state))
    }

    @Test fun `snooze is consumed after it fires`() {
        var state = FailureAlertAck.snooze(FailureAlertAck.empty(), "A")
        assertTrue(FailureAlertAck.shouldAlert("A", 3, 3, newlyCrossed = false, state))
        state = FailureAlertAck.consumeSnooze(state, "A")
        assertFalse(FailureAlertAck.shouldAlert("A", 3, 3, newlyCrossed = false, state))
    }

    @Test fun `state survives a json round trip`() {
        val state = FailureAlertAck.snooze(
            FailureAlertAck.acknowledge(FailureAlertAck.empty(), "A", 3),
            "B",
        )
        val decoded = FailureAlertAck.decode(FailureAlertAck.encode(state))
        assertNotNull(decoded)
        assertEquals(state, decoded)
        assertNull(FailureAlertAck.decode("not json"))
    }

    @Test fun `weekly digest is silent when nobody is failing`() {
        assertNull(AuthorFailureHistory.formatDigestText(AuthorFailureHistory.empty()))
        val recovered = AuthorFailureHistory.record(
            historyWith("A" to 3), "A", null, 2_000L,
        )
        assertNull(AuthorFailureHistory.formatDigestText(recovered))
    }

    @Test fun `weekly digest lists still failing authors with counts`() {
        val history = historyWith("A" to 4, "B" to 3)
        val text = AuthorFailureHistory.formatDigestText(history)
        assertNotNull(text)
        assertTrue(text!!.contains("本周仍在失败的作者（2 位）"))
        assertTrue(text.contains("A：连续失败 4 次"))
        assertTrue(text.contains("B：连续失败 3 次"))
        assertTrue(text.contains("最后一次错误：boom"))
    }
}
