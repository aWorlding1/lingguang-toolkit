package com.lingguang.toolkit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for the v1.10.0 watchdog fix (v1.11.0 hardening):
 * the 120 s install-chain watchdog must not run on a destroyed or
 * finishing activity (installLauncher.launch would throw). The fix
 * lived inline in a Handler lambda, untestable on the JVM; the guard
 * is now the pure InstallWatchdog.shouldProceed, proved here by
 * truth table.
 */
class InstallWatchdogTest {

    @Test fun `alive activity proceeds`() {
        assertTrue(InstallWatchdog.shouldProceed(isDestroyed = false, isFinishing = false))
    }

    @Test fun `destroyed activity does not proceed`() {
        assertFalse(InstallWatchdog.shouldProceed(isDestroyed = true, isFinishing = false))
    }

    @Test fun `finishing activity does not proceed`() {
        assertFalse(InstallWatchdog.shouldProceed(isDestroyed = false, isFinishing = true))
    }

    @Test fun `destroyed and finishing activity does not proceed`() {
        assertFalse(InstallWatchdog.shouldProceed(isDestroyed = true, isFinishing = true))
    }
}
