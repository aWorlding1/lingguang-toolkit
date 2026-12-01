package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.DeletePropagation
import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeletePropagationTest {

    private fun manifest(vararg entries: SyncManifest.Entry): SyncManifest.Manifest =
        SyncManifest.Manifest("1.5.0", 1_000L, entries.toList())

    private fun entry(path: String, sha: String, size: Long = 100L) =
        SyncManifest.Entry(path, sha, size, 1_000L)

    @Test fun `local-only deletion deletes on Drive`() {
        val base = manifest(entry("bundles/a/index.html", "aaa"), entry("bundles/b/index.html", "bbb"))
        val local = manifest(entry("bundles/b/index.html", "bbb"))
        val remote = manifest(entry("bundles/a/index.html", "aaa"), entry("bundles/b/index.html", "bbb"))
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertEquals(listOf("bundles/a/index.html"), plan.deleteOnDrive.map { it.path })
        assertTrue(plan.deleteLocally.isEmpty())
        assertTrue(plan.conflicts.isEmpty())
        assertFalse(plan.isEmpty)
    }

    @Test fun `remote-only deletion deletes locally`() {
        val base = manifest(entry("bundles/a/index.html", "aaa"), entry("bundles/b/index.html", "bbb"))
        val local = manifest(entry("bundles/a/index.html", "aaa"), entry("bundles/b/index.html", "bbb"))
        val remote = manifest(entry("bundles/b/index.html", "bbb"))
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertEquals(listOf("bundles/a/index.html"), plan.deleteLocally.map { it.path })
        assertTrue(plan.deleteOnDrive.isEmpty())
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test fun `file deleted on both sides is no action`() {
        val base = manifest(entry("bundles/a/index.html", "aaa"), entry("bundles/b/index.html", "bbb"))
        val local = manifest(entry("bundles/b/index.html", "bbb"))
        val remote = manifest(entry("bundles/b/index.html", "bbb"))
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertTrue(plan.isEmpty)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test fun `modified on one side and deleted on the other is a conflict`() {
        // Local modified, remote deleted.
        val base = manifest(entry("bundles/a/index.html", "aaa"))
        val local = manifest(entry("bundles/a/index.html", "aaa2"))
        val remote = manifest()
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertTrue(plan.isEmpty)
        assertEquals(1, plan.conflicts.size)
        assertEquals("bundles/a/index.html", plan.conflicts[0].path)
        // Remote modified, local deleted.
        val plan2 = DeletePropagation.plan(remote, local, base, enabled = true)
        assertTrue(plan2.isEmpty)
        assertEquals(1, plan2.conflicts.size)
        assertEquals("bundles/a/index.html", plan2.conflicts[0].path)
    }

    @Test fun `setting off means an empty plan`() {
        val base = manifest(entry("bundles/a/index.html", "aaa"))
        val local = manifest()
        val remote = manifest(entry("bundles/a/index.html", "aaa"))
        val plan = DeletePropagation.plan(local, remote, base, enabled = false)
        assertTrue(plan.isEmpty)
        assertTrue(plan.conflicts.isEmpty())
    }

    @Test fun `no baseline or no remote means an empty plan`() {
        val base = manifest(entry("bundles/a/index.html", "aaa"))
        val local = manifest()
        val remote = manifest(entry("bundles/a/index.html", "aaa"))
        assertTrue(DeletePropagation.plan(local, remote, null, enabled = true).isEmpty)
        assertTrue(DeletePropagation.plan(local, null, base, enabled = true).isEmpty)
    }

    @Test fun `a path never synced is not a deletion`() {
        // "a" exists only remotely and was never in the baseline: it is
        // a new file the local side hasn't seen, not a local deletion.
        val base = manifest(entry("bundles/b/index.html", "bbb"))
        val local = manifest(entry("bundles/b/index.html", "bbb"))
        val remote = manifest(
            entry("bundles/a/index.html", "aaa"),
            entry("bundles/b/index.html", "bbb"),
        )
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertTrue(plan.isEmpty)
    }

    @Test fun `settings blobs never propagate deletions`() {
        // presets.json AND bundles/a are both deleted locally; only
        // the real file propagates — the settings blob is excluded.
        val base = manifest(entry("presets.json", "aaa"), entry("bundles/a/index.html", "bbb"))
        val local = manifest()
        val remote = manifest(entry("presets.json", "aaa"), entry("bundles/a/index.html", "bbb"))
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertTrue(plan.deleteLocally.isEmpty())
        assertEquals(listOf("bundles/a/index.html"), plan.deleteOnDrive.map { it.path })
        assertFalse(DeletePropagation.isDeletablePath("presets.json"))
        assertTrue(DeletePropagation.isDeletablePath("profiles/x/apps.json"))
    }
}
