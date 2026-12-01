package com.lingguang.toolkit

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the v1.10.0 orphan-session fix (v1.11.0
 * hardening): SessionInstaller.install must abandon the session id
 * when anything throws after createSession succeeded. The fix had no
 * test in v1.10.0 because the flow called Android APIs directly; the
 * SessionBackend seam (added in the same wave) makes the flow
 * testable on the JVM with a fake backend.
 *
 * Honest note on "fails-before": the pre-fix code had no seam, so
 * this test cannot run against it. What it proves is the fixed
 * behaviour itself — a fake that throws after create must observe
 * exactly one abandon of the created id, and a fake that throws at
 * create must observe none. Reverting the fix (dropping the abandon
 * from the catch) fails test 1.
 */
class SessionInstallerTest {

    private class FakeBackend(
        var createId: Int = 42,
        var throwAtCreate: Throwable? = null,
        var throwAtInstall: Throwable? = null,
        var throwAtAbandon: Throwable? = null,
    ) : SessionInstaller.SessionBackend {
        val abandoned = ArrayList<Int>()
        var created = 0
        var installed = 0

        override fun createSession(): Int {
            created++
            throwAtCreate?.let { throw it }
            return createId
        }

        override fun installIntoSession(sessionId: Int, apkFile: File) {
            installed++
            throwAtInstall?.let { throw it }
        }

        override fun abandonSession(sessionId: Int) {
            abandoned.add(sessionId)
            throwAtAbandon?.let { throw it }
        }
    }

    private val apk = File("does-not-matter.apk")

    @Test fun `commit failure abandons the created session`() {
        val backend = FakeBackend(throwAtInstall = RuntimeException("commit boom"))
        val outcome = SessionInstaller.installWith(backend, apk, "com.flashapp.meizhuangdian")
        assertTrue(outcome is SessionInstaller.Outcome.FallbackNeeded)
        assertTrue((outcome as SessionInstaller.Outcome.FallbackNeeded).cause.contains("commit boom"))
        assertEquals("the created session must be abandoned exactly once",
            listOf(42), backend.abandoned)
    }

    @Test fun `create failure abandons nothing`() {
        val backend = FakeBackend(throwAtCreate = IllegalStateException("no sessions here"))
        val outcome = SessionInstaller.installWith(backend, apk, "com.flashapp.meizhuangdian")
        assertTrue(outcome is SessionInstaller.Outcome.FallbackNeeded)
        assertTrue(backend.abandoned.isEmpty())
        assertEquals(0, backend.installed)
    }

    @Test fun `success abandons nothing and reports Committed`() {
        val backend = FakeBackend()
        val outcome = SessionInstaller.installWith(backend, apk, "com.flashapp.meizhuangdian")
        assertEquals(SessionInstaller.Outcome.Committed(42, "com.flashapp.meizhuangdian"), outcome)
        assertTrue(backend.abandoned.isEmpty())
    }

    @Test fun `abandon failure still reports the original cause`() {
        val backend = FakeBackend(
            throwAtInstall = RuntimeException("commit boom"),
            throwAtAbandon = RuntimeException("abandon also failed"),
        )
        val outcome = SessionInstaller.installWith(backend, apk, "com.flashapp.meizhuangdian")
        assertTrue(outcome is SessionInstaller.Outcome.FallbackNeeded)
        // The abandon is best-effort (runCatching): its failure must
        // not mask the original commit failure.
        assertTrue((outcome as SessionInstaller.Outcome.FallbackNeeded).cause.contains("commit boom"))
        assertEquals(listOf(42), backend.abandoned)
    }
}
