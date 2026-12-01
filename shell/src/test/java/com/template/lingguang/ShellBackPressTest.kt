package com.template.lingguang

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Back-press priority (v1.13.0, the audit fix for the old
 * template's onKeyDown BACK branch): custom view first, then the
 * popup window, then WebView history, else double-press-to-exit.
 */
class ShellBackPressTest {

    @Test fun `custom view hides first even with popup and history`() {
        val d = ShellBackPress.decide(
            hasCustomView = true, hasPopup = true, canGoBack = true,
            nowMs = 10_000L, lastBackMs = 0L,
        )
        assertEquals(ShellBackPress.Action.HIDE_CUSTOM_VIEW, d.action)
        assertEquals(0L, d.lastBackMs)
    }

    @Test fun `popup closes before history`() {
        val d = ShellBackPress.decide(
            hasCustomView = false, hasPopup = true, canGoBack = true,
            nowMs = 10_000L, lastBackMs = 0L,
        )
        assertEquals(ShellBackPress.Action.CLOSE_POPUP, d.action)
    }

    @Test fun `history goes back`() {
        val d = ShellBackPress.decide(
            hasCustomView = false, hasPopup = false, canGoBack = true,
            nowMs = 10_000L, lastBackMs = 0L,
        )
        assertEquals(ShellBackPress.Action.GO_BACK, d.action)
    }

    @Test fun `first press after the window shows the exit hint and records the time`() {
        val d = ShellBackPress.decide(
            hasCustomView = false, hasPopup = false, canGoBack = false,
            nowMs = 10_000L, lastBackMs = 0L,
        )
        assertEquals(ShellBackPress.Action.SHOW_EXIT_HINT, d.action)
        assertEquals(10_000L, d.lastBackMs)
    }

    @Test fun `second press inside the window exits`() {
        val d = ShellBackPress.decide(
            hasCustomView = false, hasPopup = false, canGoBack = false,
            nowMs = 11_500L, lastBackMs = 10_000L,
        )
        assertEquals(ShellBackPress.Action.EXIT, d.action)
    }

    @Test fun `a press after the window expired shows the hint again`() {
        val d = ShellBackPress.decide(
            hasCustomView = false, hasPopup = false, canGoBack = false,
            nowMs = 12_001L, lastBackMs = 10_000L,
        )
        assertEquals(ShellBackPress.Action.SHOW_EXIT_HINT, d.action)
        assertEquals(12_001L, d.lastBackMs)
    }

    @Test fun `exactly at the window boundary exits`() {
        // Gap == 2000 is NOT > 2000, so the hint branch is skipped
        // and the press exits — the same `>` check the old template
        // and the pre-refactor handleBack used.
        val d = ShellBackPress.decide(
            hasCustomView = false, hasPopup = false, canGoBack = false,
            nowMs = 12_000L, lastBackMs = 10_000L,
        )
        assertEquals(ShellBackPress.Action.EXIT, d.action)
    }
}
