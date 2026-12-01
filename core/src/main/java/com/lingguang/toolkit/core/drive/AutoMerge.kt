package com.lingguang.toolkit.core.drive

/**
 * Auto-merge for auto-sync (v1.6.0) — pure decision logic, no Android
 * APIs, so the rule is unit-testable. The auto-sync-after-job path
 * used to never pick a conflict side (a both-sides-changed sync
 * stopped and waited for the manual screen). It now applies the
 * per-file merge (newer-mtime wins) instead of stopping — but only
 * where the merge is unambiguous:
 *
 * - only one side changed since the last sync → that side wins
 *   (same as the manual LOCAL_ONLY / REMOTE_ONLY outcome);
 * - both sides changed the same file → the newer mtime wins;
 * - both sides changed the same file with the SAME mtime but
 *   different content (SHA) → the merge cannot resolve it: the file
 *   is left for the manual screen ([AutoMergeResult.deferred]) and
 *   logged, never guessed;
 * - a path that exists on one side only is kept (uploaded or
 *   downloaded as needed);
 * - deletions are NEVER part of an auto-merge: a file deleted on one
 *   side is left alone on the other (same as v1.4.0/v1.5.0 — deletions
 *   only happen through the manual delete-propagation confirmation,
 *   core DeletePropagation). Deleted paths are reported in
 *   [AutoMergeResult.skippedDeletions] so the history can say so.
 *
 * [mergedManifest] is the manifest to record as last-synced after the
 * transfers: the winning entry per path, plus the deferred files kept
 * at their last-synced state (so the next sync still sees them as
 * conflicting and the manual screen can resolve them).
 */
object AutoMerge {

    data class AutoMergeResult(
        /** Local files to upload (local copy is newer / only local). */
        val upload: List<SyncManifest.Entry>,
        /** Remote files to download (remote copy is newer / only remote). */
        val download: List<SyncManifest.Entry>,
        /** Paths the merge could not resolve (same mtime, different SHA). */
        val deferred: List<String>,
        /** Paths deleted on one side — never auto-deleted, only reported. */
        val skippedDeletions: List<String>,
    ) {
        val hasDeferred: Boolean get() = deferred.isNotEmpty()
    }

    fun autoMerge(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
        lastSynced: SyncManifest.Manifest?,
    ): AutoMergeResult {
        val l = local.byPath()
        val r = remote.byPath()
        val base = lastSynced?.byPath() ?: emptyMap()
        val upload = ArrayList<SyncManifest.Entry>()
        val download = ArrayList<SyncManifest.Entry>()
        val deferred = ArrayList<String>()
        val skippedDeletions = ArrayList<String>()
        val paths = (l.keys + r.keys + base.keys).toSortedSet()
        for (path in paths) {
            val le = l[path]
            val re = r[path]
            val be = base[path]
            when {
                // Deleted on one side (was in the baseline, gone now):
                // never auto-delete — leave the other side alone.
                be != null && le == null && re != null -> skippedDeletions.add(path)
                be != null && re == null && le != null -> skippedDeletions.add(path)
                be != null && le == null && re == null -> {
                    // Deleted on both sides — nothing to do.
                }
                le == null && re != null -> download.add(re)
                re == null && le != null -> upload.add(le)
                le != null && re != null && le.sha256 != re.sha256 -> {
                    val localChanged = be == null || be.sha256 != le.sha256
                    val remoteChanged = be == null || be.sha256 != re.sha256
                    when {
                        // Only one side changed: that side wins outright.
                        localChanged && !remoteChanged -> upload.add(le)
                        remoteChanged && !localChanged -> download.add(re)
                        // Both changed: newer mtime wins…
                        le.mtimeMillis > re.mtimeMillis -> upload.add(le)
                        re.mtimeMillis > le.mtimeMillis -> download.add(re)
                        // …unless the mtimes are equal: unresolvable.
                        else -> deferred.add(path)
                    }
                }
                // Same content on both sides (or identical entries): nothing.
            }
        }
        return AutoMergeResult(upload, download, deferred, skippedDeletions)
    }

    /** The manifest to record as last-synced after applying [result]:
     * winners per path; deferred files stay at their baseline entry
     * (so the next sync still flags them), skipped deletions stay at
     * their surviving side's entry. */
    fun mergedManifest(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
        lastSynced: SyncManifest.Manifest?,
        result: AutoMergeResult,
    ): SyncManifest.Manifest {
        val byPath = HashMap<String, SyncManifest.Entry>()
        lastSynced?.entries?.forEach { byPath[it.path] = it }
        for (e in local.entries) byPath[e.path] = e
        for (e in remote.entries) byPath[e.path] = e
        // Winners overwrite; deferred paths revert to the baseline
        // entry so the conflict survives for the manual screen.
        for (e in result.upload) byPath[e.path] = e
        for (e in result.download) byPath[e.path] = e
        val base = lastSynced?.byPath() ?: emptyMap()
        for (path in result.deferred) {
            val be = base[path]
            if (be != null) byPath[path] = be else byPath.remove(path)
        }
        // Skipped deletions: keep the surviving side's entry (the file
        // still exists there — the sync must not pretend it is gone).
        for (path in result.skippedDeletions) {
            val surviving = local.byPath()[path] ?: remote.byPath()[path]
            if (surviving != null) byPath[path] = surviving else byPath.remove(path)
        }
        return SyncManifest.Manifest(
            appVersion = local.appVersion,
            createdMillis = System.currentTimeMillis(),
            entries = byPath.values.sortedBy { it.path },
        )
    }
}
