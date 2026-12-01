package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.SyncManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Partial-sync manifest (v1.10.0 hardening): after a sync where some
 * transfers failed, the last-synced manifest must be baseline + only
 * the transfers that actually finished. The pre-1.10.0 code recorded
 * the full result manifest after silently skipping failed files, so
 * the next sync thought they were synced and never retried them
 * (silent sync loss — a failed upload looked like success).
 *
 * The app-side glue (DriveSync's failed-path tracking + the partial
 * branch) cannot run on the JVM; this test proves the decision the
 * glue relies on: a failed file stays at its baseline entry (or
 * absent), a completed file takes its new entry.
 */
class SyncManifestPartialTest {

    private fun entry(path: String, sha: String) =
        SyncManifest.Entry(path, sha, 100L, 1000L)

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest("1.10.0", 1L, entries.toList())

    @Test fun `failed upload stays at baseline, completed upload takes new entry`() {
        val baseline = manifest(entry("a.json", "aaa"), entry("b.json", "bbb"))
        val local = manifest(entry("a.json", "aaa2"), entry("b.json", "bbb2"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = listOf(entry("a.json", "aaa2")),
            completedDownloads = emptyList(),
            local = local,
        )
        assertEquals("aaa2", partial.byPath()["a.json"]?.sha256)
        // b's upload failed: it must stay at the baseline entry, so
        // the next sync still sees it as changed and retries it.
        assertEquals("bbb", partial.byPath()["b.json"]?.sha256)
    }

    @Test fun `failed download of a new file leaves it absent`() {
        val baseline = manifest(entry("a.json", "aaa"))
        val local = manifest(entry("a.json", "aaa"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = emptyList(),
            completedDownloads = emptyList(),
            local = local,
        )
        assertNull("a never-synced file whose download failed must be absent",
            partial.byPath()["new.json"])
        assertEquals("aaa", partial.byPath()["a.json"]?.sha256)
    }

    @Test fun `completed download takes the remote entry`() {
        val baseline = manifest(entry("a.json", "aaa"))
        val local = manifest(entry("a.json", "aaa"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = emptyList(),
            completedDownloads = listOf(entry("a.json", "aaa2")),
            local = local,
        )
        assertEquals("aaa2", partial.byPath()["a.json"]?.sha256)
    }

    @Test fun `no baseline and nothing completed is an empty manifest`() {
        val partial = SyncManifest.partialManifest(
            lastSynced = null,
            completedUploads = emptyList(),
            completedDownloads = emptyList(),
            local = manifest(),
        )
        assertTrue(partial.entries.isEmpty())
    }

    // ---- retry leg (v1.11.0) -------------------------------------------
    // A partial manifest is only a fix if the NEXT sync actually
    // retries the failed files. These tests run the next sync's own
    // decision (SyncManifest.diff / decideConflict) against the
    // recorded partial manifest — the same inputs the app's syncNow
    // feeds it — and prove both legs. The download leg caught a real
    // gap in the v1.10.0 fix (see the orphan test below): the partial
    // manifest uploaded to Drive as the remote manifest dropped the
    // failed download's remote entry, so the next sync never saw the
    // file at all. partialRemoteManifest (v1.11.0) closes it.

    @Test fun `failed upload is retried by the next sync`() {
        val baseline = manifest(entry("a.json", "aaa"), entry("b.json", "bbb"))
        val local = manifest(entry("a.json", "aaa2"), entry("b.json", "bbb2"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = listOf(entry("a.json", "aaa2")),
            completedDownloads = emptyList(),
            local = local,
        )
        // The next sync reads the partial manifest as the remote
        // state: b.json still differs (bbb2 vs bbb) so it uploads
        // again; a.json already matches and is left alone.
        // NOTE: diff() is symmetric — a path that differs between
        // local and remote shows up on BOTH sides (it cannot tell
        // which side is newer). The production flow resolves that
        // via decideConflict (BOTH -> conflict prompt / MERGE),
        // which retries the upload instead of silently skipping it.
        val next = SyncManifest.diff(local, partial)
        assertEquals(listOf("b.json"), next.upload.map { it.path })
        assertEquals(listOf("b.json"), next.download.map { it.path })
        assertEquals(
            SyncManifest.ConflictKind.BOTH,
            SyncManifest.decideConflict(local, partial, baseline).kind,
        )
    }

    @Test fun `failed download is retried when the remote manifest keeps its entry`() {
        val baseline = manifest(entry("a.json", "aaa"))
        val local = manifest(entry("a.json", "aaa"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = emptyList(),
            completedDownloads = emptyList(),
            local = local,
        )
        // last-synced stays the plain partial: new.json is NOT
        // recorded as synced locally.
        assertNull(partial.byPath()["new.json"])
        // The manifest uploaded to Drive keeps new.json's remote
        // entry (the file still exists on Drive).
        val remoteAfter = SyncManifest.partialRemoteManifest(
            partial, listOf(entry("new.json", "nnn")),
        )
        assertEquals("nnn", remoteAfter.byPath()["new.json"]?.sha256)
        // The next sync sees it as a download, and the conflict
        // decision sees only the remote side changed (REMOTE_ONLY),
        // so it downloads without asking.
        val next = SyncManifest.diff(local, remoteAfter)
        assertEquals(listOf("new.json"), next.download.map { it.path })
        assertEquals(
            SyncManifest.ConflictKind.REMOTE_ONLY,
            SyncManifest.decideConflict(local, remoteAfter, partial).kind,
        )
    }

    @Test fun `failed download of a changed file keeps the remote entry (remote wins)`() {
        val baseline = manifest(entry("x.json", "old"))
        val local = manifest(entry("x.json", "old"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = emptyList(),
            completedDownloads = emptyList(),
            local = local,
        )
        assertEquals("old", partial.byPath()["x.json"]?.sha256)
        // The file changed on Drive since the baseline; the remote
        // entry (new sha) wins over the baseline entry in the
        // uploaded manifest — that is what is actually on Drive.
        val remoteAfter = SyncManifest.partialRemoteManifest(
            partial, listOf(entry("x.json", "new")),
        )
        assertEquals("new", remoteAfter.byPath()["x.json"]?.sha256)
        val next = SyncManifest.diff(local, remoteAfter)
        assertEquals(listOf("x.json"), next.download.map { it.path })
    }

    @Test fun `uploading the plain partial as the remote manifest orphans a failed download`() {
        // Documents the v1.10.0 gap: if the plain partial manifest
        // were uploaded to Drive as the remote manifest, the failed
        // download's file would vanish from the remote inventory and
        // the next sync would never retry it. This test pins the
        // failure mode partialRemoteManifest exists to prevent.
        val baseline = manifest(entry("a.json", "aaa"))
        val local = manifest(entry("a.json", "aaa"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = emptyList(),
            completedDownloads = emptyList(),
            local = local,
        )
        val next = SyncManifest.diff(local, partial)
        assertTrue(
            "without its remote entry the failed download is invisible to the next sync",
            next.download.none { it.path == "new.json" },
        )
    }

    @Test fun `combined failed upload and failed download both retry on the next sync`() {
        val baseline = manifest(entry("a.json", "aaa"), entry("b.json", "bbb"))
        val local = manifest(entry("a.json", "aaa2"), entry("b.json", "bbb2"))
        val partial = SyncManifest.partialManifest(
            lastSynced = baseline,
            completedUploads = listOf(entry("a.json", "aaa2")),
            completedDownloads = emptyList(),
            local = local,
        )
        val remoteAfter = SyncManifest.partialRemoteManifest(
            partial, listOf(entry("new.json", "nnn")),
        )
        val next = SyncManifest.diff(local, remoteAfter)
        assertEquals(listOf("b.json"), next.upload.map { it.path })
        // b.json also differs between local (bbb2) and remote (bbb),
        // so diff() lists it on the download side too — see the
        // symmetric-diff note in the upload-retry test above.
        assertEquals(listOf("b.json", "new.json"), next.download.map { it.path })
        // Both sides genuinely diverged since the baseline (local b
        // changed, remote new.json appeared), so the next sync
        // surfaces a conflict and MERGE / per-file picks retry both
        // — the files are not silently skipped.
        assertEquals(
            SyncManifest.ConflictKind.BOTH,
            SyncManifest.decideConflict(local, remoteAfter, partial).kind,
        )
    }
}
