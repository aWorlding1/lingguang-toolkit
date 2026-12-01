package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.PerFileConflict
import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerFileConflictTest {

    private fun entry(path: String, content: String, mtime: Long = 1_000L) =
        SyncManifest.Entry(path, SyncManifest.sha256Hex(content.toByteArray(Charsets.UTF_8)), content.length.toLong(), mtime)

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest("1.7.0", 1_000L, entries.toList())

    @Test fun `conflicted files are the both-sides-changed ones only`() {
        val base = manifest(entry("bundles/a/x", "v1"), entry("bundles/b/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 3000L), entry("bundles/b/x", "v2-local", 3000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L), entry("bundles/b/x", "v1"))
        val files = PerFileConflict.conflictedFiles(local, remote, base)
        assertEquals(listOf("bundles/a/x"), files.map { it.path })
        assertEquals(3000L, files[0].localMtimeMillis)
        assertEquals(2000L, files[0].remoteMtimeMillis)
        assertFalse(files[0].sameMtime)
    }

    @Test fun `same mtime different content is flagged same-mtime`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 2000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val files = PerFileConflict.conflictedFiles(local, remote, base)
        assertEquals(1, files.size)
        assertTrue(files[0].sameMtime)
    }

    @Test fun `per-file pick overrides mtime newer wins`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        // Local is newer, but the user picks the remote copy.
        val local = manifest(entry("bundles/a/x", "v2-local", 3000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val r = PerFileConflict.apply(
            local, remote, base,
            mapOf("bundles/a/x" to PerFileConflict.Side.REMOTE),
        )
        assertEquals(listOf("bundles/a/x"), r.download.map { it.path })
        assertTrue(r.upload.isEmpty())
        assertTrue(r.deferred.isEmpty())
        // The merged manifest holds the remote entry (SHA of "v2-remote").
        assertEquals(
            SyncManifest.sha256Hex("v2-remote".toByteArray(Charsets.UTF_8)),
            r.mergedManifest.byPath()["bundles/a/x"]!!.sha256,
        )
    }

    @Test fun `undecided file stays deferred and keeps its baseline entry`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 3000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val r = PerFileConflict.apply(local, remote, base, emptyMap())
        assertTrue(r.upload.isEmpty())
        assertTrue(r.download.isEmpty())
        assertEquals(listOf("bundles/a/x"), r.deferred)
        assertTrue(r.hasDeferred)
        // The merged manifest keeps the baseline entry, so the next
        // sync still sees this file as conflicting.
        assertEquals(
            SyncManifest.sha256Hex("v1".toByteArray(Charsets.UTF_8)),
            r.mergedManifest.byPath()["bundles/a/x"]!!.sha256,
        )
    }

    @Test fun `same-mtime file stays deferred when undecided resolves when picked`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 2000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val undecided = PerFileConflict.apply(local, remote, base, emptyMap())
        assertEquals(listOf("bundles/a/x"), undecided.deferred)
        val picked = PerFileConflict.apply(
            local, remote, base,
            mapOf("bundles/a/x" to PerFileConflict.Side.LOCAL),
        )
        assertTrue(picked.deferred.isEmpty())
        assertEquals(listOf("bundles/a/x"), picked.upload.map { it.path })
    }

    @Test fun `non-conflicted paths still follow the auto-merge rule`() {
        val base = manifest(
            entry("bundles/a/x", "v1"),
            entry("bundles/b/x", "v1"),
            entry("bundles/c/x", "v1"),
        )
        val local = manifest(
            entry("bundles/a/x", "v2-local", 3000L),
            entry("bundles/b/x", "v2-local", 3000L),
            entry("bundles/c/x", "v1"),
        )
        val remote = manifest(
            entry("bundles/a/x", "v2-remote", 2000L),
            entry("bundles/b/x", "v1"),
            entry("bundles/c/x", "v2-remote", 2000L),
        )
        // a is conflicted (user picks local); b only local changed;
        // c only remote changed.
        val r = PerFileConflict.apply(
            local, remote, base,
            mapOf("bundles/a/x" to PerFileConflict.Side.LOCAL),
        )
        assertEquals(listOf("bundles/a/x", "bundles/b/x"), r.upload.map { it.path })
        assertEquals(listOf("bundles/c/x"), r.download.map { it.path })
        assertTrue(r.deferred.isEmpty())
    }

    @Test fun `no conflict means no conflicted files and empty apply`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2", 2000L))
        val remote = manifest(entry("bundles/a/x", "v1"))
        assertTrue(PerFileConflict.conflictedFiles(local, remote, base).isEmpty())
        val r = PerFileConflict.apply(local, remote, base, emptyMap())
        assertEquals(listOf("bundles/a/x"), r.upload.map { it.path })
        assertTrue(r.deferred.isEmpty())
    }

    @Test fun `decideConflict BOTH carries the conflicted file list`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 3000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val info = SyncManifest.decideConflict(local, remote, base)
        assertEquals(SyncManifest.ConflictKind.BOTH, info.kind)
        assertEquals(listOf("bundles/a/x"), info.conflictedFiles.map { it.path })
    }
}
