package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.DeletePropagation
import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Delete-plan preview v2 (v1.9.0): the plan's confirmation text is
 * a pure function — which files are deleted on each side, each with
 * its size and mtime, per-side totals, and a grand total — so the
 * sync screen shows exactly what confirming would do before
 * anything is deleted.
 */
class DeletePropagationPreviewTest {

    private fun manifest(vararg entries: SyncManifest.Entry): SyncManifest.Manifest =
        SyncManifest.Manifest("1.9.0", 1_000L, entries.toList())

    private fun entry(path: String, sha: String, size: Long, mtime: Long) =
        SyncManifest.Entry(path, sha, size, mtime)

    @Test fun `plan entries carry the surviving copy mtime`() {
        val base = manifest(
            entry("bundles/a/index.html", "aaa", 100L, 1_000L),
            entry("bundles/b/index.html", "bbb", 200L, 2_000L),
        )
        val local = manifest(entry("bundles/b/index.html", "bbb", 200L, 2_000L))
        val remote = manifest(
            entry("bundles/a/index.html", "aaa", 100L, 1_000L),
            entry("bundles/b/index.html", "bbb", 200L, 2_000L),
        )
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertEquals(1, plan.deleteOnDrive.size)
        assertEquals(100L, plan.deleteOnDrive[0].size)
        assertEquals(1_000L, plan.deleteOnDrive[0].mtimeMillis)
    }

    @Test fun `byte totals add up per side and overall`() {
        val base = manifest(
            entry("bundles/a/index.html", "aaa", 100L, 1_000L),
            entry("bundles/b/index.html", "bbb", 200L, 2_000L),
            entry("bundles/c/index.html", "ccc", 300L, 3_000L),
        )
        // a deleted locally → delete on Drive (100 B).
        // c deleted on Drive → delete locally (300 B).
        val local = manifest(
            entry("bundles/b/index.html", "bbb", 200L, 2_000L),
            entry("bundles/c/index.html", "ccc", 300L, 3_000L),
        )
        val remote = manifest(
            entry("bundles/a/index.html", "aaa", 100L, 1_000L),
            entry("bundles/b/index.html", "bbb", 200L, 2_000L),
        )
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertEquals(100L, plan.deleteOnDriveBytes)
        assertEquals(300L, plan.deleteLocallyBytes)
        assertEquals(400L, plan.totalBytes)
        assertEquals(2, plan.totalDeletions)
    }

    @Test fun `preview text lists files sizes mtimes and totals`() {
        val base = manifest(
            entry("bundles/a/index.html", "aaa", 1024L, 1_000L),
            entry("bundles/b/index.html", "bbb", 2048L, 2_000L),
        )
        val local = manifest(entry("bundles/b/index.html", "bbb", 2048L, 2_000L))
        val remote = manifest(
            entry("bundles/a/index.html", "aaa", 1024L, 1_000L),
            entry("bundles/b/index.html", "bbb", 2048L, 2_000L),
        )
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        val text = plan.formatPreviewText()
        assertTrue(text.contains("将在 Drive 上删除 1 个文件（共 1 KB）"))
        assertTrue(text.contains("bundles/a/index.html"))
        assertTrue(text.contains("1 KB"))
        assertTrue(text.contains("总计删除 1 个文件（1 KB）"))
        assertTrue(text.contains("确认后才开始同步"))
    }

    @Test fun `preview text shows conflicts and never deletes them`() {
        val base = manifest(entry("bundles/a/index.html", "aaa", 100L, 1_000L))
        val local = manifest(entry("bundles/a/index.html", "aaa2", 150L, 5_000L))
        val remote = manifest()
        val plan = DeletePropagation.plan(local, remote, base, enabled = true)
        assertTrue(plan.isEmpty)
        assertEquals(1, plan.conflicts.size)
        val text = plan.formatPreviewText()
        assertTrue(text.contains("一边改过、一边删了，不会被删除"))
        assertTrue(text.contains("bundles/a/index.html"))
        assertTrue(text.contains("本机已修改，Drive 上已删除"))
    }

    @Test fun `empty plan formats as nothing to delete`() {
        val plan = DeletePropagation.Plan(emptyList(), emptyList(), emptyList())
        assertEquals("没有要删除的文件。", plan.formatPreviewText())
        assertEquals(0L, plan.totalBytes)
    }
}
