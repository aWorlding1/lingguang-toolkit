package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.PerFileConflict
import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Conflict preview v2 (v1.9.0): every preview line carries the
 * file's size AND both mtimes; files new on Drive get their own
 * list; "新文件全部用 Drive 的" sets REMOTE for exactly those
 * files and leaves the conflicted picks untouched; a new file the
 * user explicitly skips this time is deferred, not downloaded.
 */
class PerFileConflictPreviewV2Test {

    private fun entry(path: String, content: String, mtime: Long = 1_000L) =
        SyncManifest.Entry(path, SyncManifest.sha256Hex(content.toByteArray(Charsets.UTF_8)), content.length.toLong(), mtime)

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest("1.9.0", 1_000L, entries.toList())

    /**
     * a: conflicted (both changed). b: only local changed.
     * c: only remote changed. d: NEW on Drive (remote-only).
     * e: local-only (new locally).
     */
    private fun fixtures(): Triple<SyncManifest.Manifest, SyncManifest.Manifest, SyncManifest.Manifest> {
        val base = manifest(
            entry("bundles/a/x", "v1", 1_000L),
            entry("bundles/b/x", "v1", 1_000L),
            entry("bundles/c/x", "v1", 1_000L),
            entry("bundles/e/x", "v1", 1_000L),
        )
        val local = manifest(
            entry("bundles/a/x", "v2-local-aaa", 3_000L),
            entry("bundles/b/x", "v2-local-bb", 3_000L),
            entry("bundles/c/x", "v1", 1_000L),
            entry("bundles/e/x", "v1", 1_000L),
        )
        val remote = manifest(
            entry("bundles/a/x", "v2-remote", 2_000L),
            entry("bundles/b/x", "v1", 1_000L),
            entry("bundles/c/x", "v2-remote-cc", 2_000L),
            entry("bundles/d/x", "new-on-drive", 4_000L),
            entry("bundles/e/x", "v1", 1_000L),
        )
        return Triple(base, local, remote)
    }

    @Test fun `preview lines carry size and both mtimes`() {
        val (base, local, remote) = fixtures()
        val preview = PerFileConflict.preview(
            local, remote, base,
            mapOf("bundles/a/x" to PerFileConflict.Side.LOCAL),
        )
        // Upload line for the conflicted file a: local 12 B @3000, remote 9 B @2000.
        val aLine = preview.uploadLines.first { it.path == "bundles/a/x" }
        assertEquals(12L, aLine.localSize)
        assertEquals(9L, aLine.remoteSize)
        assertEquals(3_000L, aLine.localMtimeMillis)
        assertEquals(2_000L, aLine.remoteMtimeMillis)
        val text = aLine.lineText("↑")
        assertTrue(text.contains("bundles/a/x"))
        assertTrue(text.contains("12 B"))
        assertTrue(text.contains("9 B"))
        // Both mtimes render (exact clock time is timezone-dependent,
        // so only assert the date-ish shape is present, not the hour).
        assertTrue(text.contains("1970-01-01") || text.contains("1969-12-31"))
        assertEquals("无", PerFileConflict.formatTime(null))
        assertEquals("无", PerFileConflict.formatTime(0L))
        // Download line for the remote-only change c + the new file d.
        val cLine = preview.downloadLines.first { it.path == "bundles/c/x" }
        assertEquals(12L, cLine.remoteSize)
        assertEquals(2_000L, cLine.remoteMtimeMillis)
        // Deferred line for an undecided conflicted file shows both sides.
        val undecided = PerFileConflict.preview(local, remote, base, emptyMap())
        assertEquals(listOf("bundles/a/x"), undecided.deferred)
        val dLine = undecided.deferredLines.first { it.path == "bundles/a/x" }
        assertEquals(12L, dLine.localSize)
        assertEquals(9L, dLine.remoteSize)
    }

    @Test fun `new on Drive files are listed separately`() {
        val (base, local, remote) = fixtures()
        val preview = PerFileConflict.preview(local, remote, base, emptyMap())
        assertEquals(listOf("bundles/d/x"), preview.driveNew.map { it.path })
        assertEquals("new-on-drive".length.toLong(), preview.driveNewBytes)
        // A new-on-Drive file is downloaded by default (no pick needed).
        assertTrue(preview.download.any { it.path == "bundles/d/x" })
    }

    @Test fun `bulk drive new sets remote only for new files`() {
        val (base, local, remote) = fixtures()
        val before = mapOf(
            "bundles/a/x" to PerFileConflict.Side.LOCAL, // conflicted pick: must survive
            "bundles/d/x" to PerFileConflict.Side.UNDECIDED, // new file: explicitly skipped before
        )
        val newFiles = PerFileConflict.newOnDriveFiles(local, remote)
        assertEquals(listOf("bundles/d/x"), newFiles.map { it.path })
        val after = PerFileConflict.bulkDriveNew(newFiles, before)
        assertEquals(PerFileConflict.Side.REMOTE, after["bundles/d/x"])
        assertEquals(PerFileConflict.Side.LOCAL, after["bundles/a/x"])
        // The input map is not mutated.
        assertEquals(PerFileConflict.Side.UNDECIDED, before["bundles/d/x"])
        // And the bulk rule changes nothing for the conflicted file in the preview.
        val preview = PerFileConflict.preview(local, remote, base, after)
        assertTrue(preview.upload.any { it.path == "bundles/a/x" })
        assertTrue(preview.download.any { it.path == "bundles/d/x" })
    }

    @Test fun `a new file explicitly skipped is deferred not downloaded`() {
        val (base, local, remote) = fixtures()
        val decisions = mapOf("bundles/d/x" to PerFileConflict.Side.UNDECIDED)
        val applied = PerFileConflict.apply(local, remote, base, decisions)
        assertFalse(applied.download.any { it.path == "bundles/d/x" })
        assertTrue(applied.deferred.contains("bundles/d/x"))
        // The merged manifest must NOT record it (next sync still flags it as new).
        assertFalse(applied.mergedManifest.entries.any { it.path == "bundles/d/x" })
        // …while an unpicked new file downloads and IS recorded.
        val applied2 = PerFileConflict.apply(local, remote, base, emptyMap())
        assertTrue(applied2.download.any { it.path == "bundles/d/x" })
        assertTrue(applied2.mergedManifest.entries.any { it.path == "bundles/d/x" })
    }

    @Test fun `bulk drive new on empty new list returns the same decisions`() {
        val (_, local, remote) = fixtures()
        val decisions = mapOf("bundles/a/x" to PerFileConflict.Side.REMOTE)
        // No new files when local == remote set minus nothing: use local vs local.
        val none = PerFileConflict.newOnDriveFiles(local, local)
        assertTrue(none.isEmpty())
        assertEquals(decisions, PerFileConflict.bulkDriveNew(none, decisions))
        assertTrue(PerFileConflict.newOnDriveFiles(local, remote).isNotEmpty())
    }
}
