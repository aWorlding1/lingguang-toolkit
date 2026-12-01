package com.template.lingguang

/**
 * Pure back-press decision for [PlayerActivity] (v1.13.0) — no
 * Android APIs, so it is unit-testable on the JVM (see
 * shell/src/test/.../ShellBackPressTest).
 *
 * Priority (the old template's `onKeyDown` BACK branch, minus the
 * builder-platform paths — floating window, JS back-hook — which the
 * source-built shell deliberately does not replicate):
 *  1. a fullscreen-video custom view is showing → hide it;
 *  2. a popup WebView (`window.open()`) is open → close it and
 *     return to the main WebView (the old multi-window switch,
 *     collapsed: the old code switched to the previous window in
 *     its list; with one overlay popup at a time, closing it is the
 *     same user-visible result);
 *  3. WebView history → go back;
 *  4. otherwise double-press-to-exit within [doublePressMs]
 *     (first press shows the hint, second press exits).
 */
object ShellBackPress {

    enum class Action {
        HIDE_CUSTOM_VIEW,
        CLOSE_POPUP,
        GO_BACK,
        SHOW_EXIT_HINT,
        EXIT,
    }

    data class Decision(val action: Action, val lastBackMs: Long)

    fun decide(
        hasCustomView: Boolean,
        hasPopup: Boolean,
        canGoBack: Boolean,
        nowMs: Long,
        lastBackMs: Long,
        doublePressMs: Long = 2000L,
    ): Decision = when {
        hasCustomView -> Decision(Action.HIDE_CUSTOM_VIEW, lastBackMs)
        hasPopup -> Decision(Action.CLOSE_POPUP, lastBackMs)
        canGoBack -> Decision(Action.GO_BACK, lastBackMs)
        nowMs - lastBackMs > doublePressMs -> Decision(Action.SHOW_EXIT_HINT, nowMs)
        else -> Decision(Action.EXIT, lastBackMs)
    }
}
