package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.PerFileConflict
import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sync conflict preview (v1.8.0): PerFileConflict.preview summarises
 * what apply() would do — upload/download entries + byte totals,
 * deferred paths, merged file count — so the dialog can refresh it
 * on every pick change without re-running a diff or a Drive fetch.
 */
class PerFileConflictPreviewTest {

    private fun entry(path: String, content: String, mtime: Long = 1_000L) =
        SyncManifest.Entry(path, SyncManifest.sha256Hex(content.toByteArray(Charsets.UTF_8)), content.length.toLong(), mtime)

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest("1.8.0", 1_000L, entries.toList())

    /** a: conflicted (both sides changed). b: only local changed. c: only remote changed. */
    private fun fixtures() = Triple(
        manifest(entry("bundles/a/x", "v1"), entry("bundles/b/x", "v1"), entry("bundles/c/x", "v1")),
        manifest(
            entry("bundles/a/x", "v2-local-aaa", 3000L),
            entry("bundles/b/x", "v2-local-bb", 3000L),
            entry("bundles/c/x", "v1"),
        ),
        manifest(
            entry("bundles/a/x", "v2-remote", 2000L),
            entry("bundles/b/x", "v1"),
            entry("bundles/c/x", "v2-remote-cc", 2000L),
        ),
    )

    @Test fun `preview math matches apply`() {
        val (base, local, remote) = fixtures()
        val decisions = mapOf("bundles/a/x" to PerFileConflict.Side.LOCAL)
        val applied = PerFileConflict.apply(local, remote, base, decisions)
        val preview = PerFileConflict.preview(local, remote, base, decisions)
        assertEquals(applied.upload.map { it.path }, preview.upload.map { it.path })
        assertEquals(applied.download.map { it.path }, preview.download.map { it.path })
        assertEquals(applied.deferred, preview.deferred)
        assertEquals(applied.upload.sumOf { it.size }, preview.uploadBytes)
        assertEquals(applied.download.sumOf { it.size }, preview.downloadBytes)
        assertEquals(2, preview.uploadCount) // a (picked local) + b (only local changed)
        assertEquals(1, preview.downloadCount) // c (only remote changed)
        assertEquals(applied.mergedManifest.entries.size, preview.mergedFileCount)
        assertEquals(3, preview.mergedFileCount)
    }

    @Test fun `flipping one pick moves its bytes between totals`() {
        val (base, local, remote) = fixtures()
        val localPick = PerFileConflict.preview(
            local, remote, base,
            mapOf("bundles/a/x" to PerFileConflict.Side.LOCAL),
        )
        val remotePick = PerFileConflict.preview(
            local, remote, base,
            mapOf("bundles/a/x" to PerFileConflict.Side.REMOTE),
        )
        // "v2-local-aaa" is 12 bytes, "v2-remote" is 9 bytes; b/c are unchanged by the flip.
        assertEquals(localPick.uploadBytes - 12L, remotePick.uploadBytes)
        assertEquals(localPick.downloadBytes + 9L, remotePick.downloadBytes)
        assertEquals(2, remotePick.downloadCount)
        assertEquals(1, remotePick.uploadCount)
    }

    @Test fun `undecided conflicted file is deferred and in neither byte total`() {
        val (base, local, remote) = fixtures()
        val preview = PerFileConflict.preview(local, remote, base, emptyMap())
        assertEquals(listOf("bundles/a/x"), preview.deferred)
        // Only b uploads (local-only change) and c downloads (remote-only change).
        assertEquals(listOf("bundles/b/x"), preview.upload.map { it.path })
        assertEquals(listOf("bundles/c/x"), preview.download.map { it.path })
        assertEquals("v2-local-bb".length.toLong(), preview.uploadBytes)
        assertEquals("v2-remote-cc".length.toLong(), preview.downloadBytes)
    }

    @Test fun `empty decisions defer all conflicted files`() {
        val base = manifest(entry("bundles/a/x", "v1"), entry("bundles/b/x", "v1"))
        val local = manifest(
            entry("bundles/a/x", "v2-local", 3000L),
            entry("bundles/b/x", "v2-local", 3000L),
        )
        val remote = manifest(
            entry("bundles/a/x", "v2-remote", 2000L),
            entry("bundles/b/x", "v2-remote", 2000L),
        )
        val preview = PerFileConflict.preview(local, remote, base, emptyMap())
        assertEquals(listOf("bundles/a/x", "bundles/b/x"), preview.deferred)
        assertTrue(preview.upload.isEmpty())
        assertTrue(preview.download.isEmpty())
        assertEquals(0L, preview.uploadBytes)
        assertEquals(0L, preview.downloadBytes)
    }
}
