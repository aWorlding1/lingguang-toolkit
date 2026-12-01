package com.lingguang.toolkit

/**
 * v1.11.0: the 120 s install-chain watchdog's liveness guard as a
 * pure function, so the JVM test can prove it. The v1.10.0 fix
 * (return early when the activity is destroyed/finishing) lived
 * inline in the Handler lambda, which no JVM test could reach —
 * the guard is exactly `!isDestroyed && !isFinishing`, and a
 * future edit that drops half of it fails InstallWatchdogTest.
 *
 * v1.16.0: moved out of the deleted LibraryActivity.kt unchanged.
 */
internal object InstallWatchdog {
    fun shouldProceed(isDestroyed: Boolean, isFinishing: Boolean): Boolean =
        !isDestroyed && !isFinishing
}
