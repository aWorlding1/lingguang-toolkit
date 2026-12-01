package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.AutoMerge
import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoMergeTest {

    private fun entry(path: String, content: String, mtime: Long = 1_000L) =
        SyncManifest.Entry(path, SyncManifest.sha256Hex(content.toByteArray(Charsets.UTF_8)), content.length.toLong(), mtime)

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest("1.6.0", 1_000L, entries.toList())

    @Test fun `only local side changed wins without asking`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2", 2000L))
        val remote = manifest(entry("bundles/a/x", "v1"))
        val r = AutoMerge.autoMerge(local, remote, base)
        assertEquals(listOf("bundles/a/x"), r.upload.map { it.path })
        assertTrue(r.download.isEmpty())
        assertTrue(r.deferred.isEmpty())
    }

    @Test fun `only remote side changed wins without asking`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v1"))
        val remote = manifest(entry("bundles/a/x", "v2", 2000L))
        val r = AutoMerge.autoMerge(local, remote, base)
        assertEquals(listOf("bundles/a/x"), r.download.map { it.path })
        assertTrue(r.upload.isEmpty())
    }

    @Test fun `both changed newer mtime wins either direction`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 3000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val r = AutoMerge.autoMerge(local, remote, base)
        assertEquals(listOf("bundles/a/x"), r.upload.map { it.path })
        assertTrue(r.download.isEmpty())
        assertTrue(r.deferred.isEmpty())

        val r2 = AutoMerge.autoMerge(
            manifest(entry("bundles/a/x", "v2-local", 1500L)),
            manifest(entry("bundles/a/x", "v2-remote", 2500L)),
            base,
        )
        assertEquals(listOf("bundles/a/x"), r2.download.map { it.path })
    }

    @Test fun `same mtime different sha is deferred never guessed`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 2000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val r = AutoMerge.autoMerge(local, remote, base)
        assertTrue(r.upload.isEmpty())
        assertTrue(r.download.isEmpty())
        assertEquals(listOf("bundles/a/x"), r.deferred)
    }

    @Test fun `one-side-only files are kept`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v1"), entry("bundles/b/y", "new-local"))
        val remote = manifest(entry("bundles/a/x", "v1"), entry("bundles/c/z", "new-remote"))
        val r = AutoMerge.autoMerge(local, remote, base)
        assertEquals(listOf("bundles/b/y"), r.upload.map { it.path })
        assertEquals(listOf("bundles/c/z"), r.download.map { it.path })
    }

    @Test fun `deletions are never auto-applied`() {
        val base = manifest(entry("bundles/a/x", "v1"), entry("bundles/b/y", "v1"))
        // Deleted locally, still on Drive: must NOT download-delete or upload-delete.
        val local = manifest(entry("bundles/a/x", "v1"))
        val remote = manifest(entry("bundles/a/x", "v1"), entry("bundles/b/y", "v1"))
        val r = AutoMerge.autoMerge(local, remote, base)
        assertTrue(r.upload.isEmpty())
        assertTrue(r.download.isEmpty())
        assertEquals(listOf("bundles/b/y"), r.skippedDeletions)
        // Deleted on Drive, still local: same.
        val r2 = AutoMerge.autoMerge(remote, local, base)
        assertEquals(listOf("bundles/b/y"), r2.skippedDeletions)
    }

    @Test fun `identical manifests produce no actions`() {
        val m = manifest(entry("bundles/a/x", "v1"))
        val r = AutoMerge.autoMerge(m, m, m)
        assertTrue(r.upload.isEmpty())
        assertTrue(r.download.isEmpty())
        assertTrue(r.deferred.isEmpty())
    }

    @Test fun `merged manifest keeps deferred at baseline`() {
        val base = manifest(entry("bundles/a/x", "v1"))
        val local = manifest(entry("bundles/a/x", "v2-local", 2000L))
        val remote = manifest(entry("bundles/a/x", "v2-remote", 2000L))
        val r = AutoMerge.autoMerge(local, remote, base)
        val merged = AutoMerge.mergedManifest(local, remote, base, r)
        // The deferred file stays at the baseline content, so the next
        // sync still flags it for the manual screen.
        assertEquals(base.byPath()["bundles/a/x"]?.sha256, merged.byPath()["bundles/a/x"]?.sha256)
    }
}
