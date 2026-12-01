package com.lingguang.toolkit.core.drive

/**
 * Per-file conflict resolution (v1.7.0) — pure decision logic, no
 * Android APIs, so the rule is unit-testable. The manual sync screen
 * used to offer one whole-sync three-way choice ([用 Drive 的] /
 * [用本地的] / [合并]) for every both-sides-changed file at once.
 * It now lists the conflicted files INDIVIDUALLY: each file gets its
 * own [用本地的] / [用 Drive 的] pick (plus [全部用本地的] /
 * [全部用 Drive 的] shortcuts), and the decision is applied here.
 *
 * A file is conflicted when BOTH sides changed it since the last
 * sync (different SHA on each side vs the baseline; with no baseline,
 * present on both sides with different SHA). The non-conflicted
 * paths resolve exactly like the v1.6.0 auto-merge (only-one-side-
 * changed wins, one-side-only files are kept) — this object only
 * overrides the conflicted paths with the user's per-file pick:
 *
 * - pick LOCAL → upload the local copy;
 * - pick REMOTE → download the remote copy;
 * - pick neither (UNDECIDED) → the file stays deferred: it is NOT
 *   resolved, it is NOT silently merged, and the merged manifest
 *   keeps it at its last-synced state so the next sync still flags
 *   it. A same-mtime/different-SHA file is deferred the same way
 *   when the user picks neither side (and only then — picking a
 *   side resolves it even when the mtimes are equal, because the
 *   user explicitly chose).
 *
 * Deletions are never part of a per-file resolution either (same as
 * the auto-merge): a file deleted on one side is reported in
 * [ApplyResult.skippedDeletions] and left alone.
 */
object PerFileConflict {

    enum class Side { LOCAL, REMOTE, UNDECIDED }

    data class ConflictedFile(
        val path: String,
        val localSize: Long,
        val localMtimeMillis: Long,
        val remoteSize: Long,
        val remoteMtimeMillis: Long,
        /** Same mtime but different content — the merge cannot guess. */
        val sameMtime: Boolean,
    )

    data class ApplyResult(
        /** Local files to upload (local copy is newer / only local / user picked local). */
        val upload: List<SyncManifest.Entry>,
        /** Remote files to download (remote copy is newer / only remote / user picked remote). */
        val download: List<SyncManifest.Entry>,
        /** Paths the user left undecided — still conflicting after this sync. */
        val deferred: List<String>,
        /** Paths deleted on one side — never auto-deleted, only reported. */
        val skippedDeletions: List<String>,
        /** The manifest to record as last-synced after the transfers. */
        val mergedManifest: SyncManifest.Manifest,
    ) {
        val hasDeferred: Boolean get() = deferred.isNotEmpty()
    }

    /**
     * The conflicted files for a sync: both sides changed the same
     * path since [lastSynced] (or, with no baseline, both sides hold
     * a different copy). Sorted by path so the screen is stable.
     */
    fun conflictedFiles(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
        lastSynced: SyncManifest.Manifest?,
    ): List<ConflictedFile> {
        val l = local.byPath()
        val r = remote.byPath()
        val base = lastSynced?.byPath() ?: emptyMap()
        val out = ArrayList<ConflictedFile>()
        for (path in (l.keys intersect r.keys).toSortedSet()) {
            val le = l[path]!!
            val re = r[path]!!
            if (le.sha256 == re.sha256) continue
            val localChanged = base[path] == null || base[path]!!.sha256 != le.sha256
            val remoteChanged = base[path] == null || base[path]!!.sha256 != re.sha256
            if (!localChanged || !remoteChanged) continue
            out.add(
                ConflictedFile(
                    path = path,
                    localSize = le.size,
                    localMtimeMillis = le.mtimeMillis,
                    remoteSize = re.size,
                    remoteMtimeMillis = re.mtimeMillis,
                    sameMtime = le.mtimeMillis == re.mtimeMillis,
                ),
            )
        }
        return out
    }

    /**
     * Apply the user's per-file decisions. [decisions] maps path →
     * side; a conflicted path missing from the map counts as
     * UNDECIDED (never silently resolved). Non-conflicted paths
     * follow the v1.6.0 auto-merge rule.
     *
     * v1.9.0: [decisions] may ALSO carry picks for files that are
     * new on Drive (present remotely, no local copy). Those files
     * are not conflicted — the auto-merge downloads them by default
     * — but an explicit UNDECIDED pick defers one ("这次跳过": it is
     * left out of this sync's downloads and stays absent from the
     * merged manifest, so the next sync still flags it as new).
     * Any other pick (REMOTE, LOCAL, or absent) downloads it, as
     * before. This is what the dialog's "新文件全部用 Drive 的"
     * bulk rule writes: REMOTE for every new-on-Drive path, leaving
     * the conflicted files' picks untouched.
     */
    fun apply(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
        lastSynced: SyncManifest.Manifest?,
        decisions: Map<String, Side>,
    ): ApplyResult {
        val conflicted = conflictedFiles(local, remote, lastSynced)
        val conflictedPaths = conflicted.map { it.path }.toSet()
        // Base: the v1.6.0 auto-merge for everything non-conflicted.
        val base = AutoMerge.autoMerge(local, remote, lastSynced)
        val upload = base.upload.filter { it.path !in conflictedPaths }.toMutableList()
        val download = base.download.filter { it.path !in conflictedPaths }.toMutableList()
        val deferred = base.deferred.filter { it !in conflictedPaths }.toMutableList()
        val l = local.byPath()
        val r = remote.byPath()
        for (file in conflicted) {
            when (decisions[file.path] ?: Side.UNDECIDED) {
                Side.LOCAL -> upload.add(l[file.path]!!)
                Side.REMOTE -> download.add(r[file.path]!!)
                Side.UNDECIDED -> deferred.add(file.path)
            }
        }
        // v1.9.0: new-on-Drive files the user explicitly skipped this
        // time (UNDECIDED in the decisions map) come OUT of the
        // download list and join the deferred set; anything else
        // (REMOTE, LOCAL, or no pick) downloads as before.
        val newPaths = newOnDriveFiles(local, remote).map { it.path }.toSet()
        val skippedNew = download.filter { it.path in newPaths && decisions[it.path] == Side.UNDECIDED }
        if (skippedNew.isNotEmpty()) {
            download.removeAll(skippedNew.toSet())
            deferred.addAll(skippedNew.map { it.path })
        }
        val adjusted = AutoMerge.AutoMergeResult(
            upload = upload.sortedBy { it.path },
            download = download.sortedBy { it.path },
            deferred = deferred.sorted(),
            skippedDeletions = base.skippedDeletions,
        )
        return ApplyResult(
            upload = adjusted.upload,
            download = adjusted.download,
            deferred = adjusted.deferred,
            skippedDeletions = adjusted.skippedDeletions,
            mergedManifest = AutoMerge.mergedManifest(local, remote, lastSynced, adjusted),
        )
    }

    /**
     * Files that are new on Drive (v1.9.0): present in the remote
     * manifest with no local copy at all. "New on Drive" means
     * exactly that — no local copy — never a file both sides hold.
     * Sorted by path so the screen is stable.
     */
    fun newOnDriveFiles(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
    ): List<SyncManifest.Entry> {
        val l = local.byPath()
        return remote.entries.filter { it.path !in l }.sortedBy { it.path }
    }

    /**
     * The "新文件全部用 Drive 的" bulk rule (v1.9.0): set REMOTE for
     * every new-on-Drive path in [newFiles], and touch NOTHING else
     * in [decisions] — a conflicted file's pick (or lack of one)
     * survives the bulk rule unchanged. Returns the new decisions
     * map (the input map is not mutated).
     */
    fun bulkDriveNew(
        newFiles: List<SyncManifest.Entry>,
        decisions: Map<String, Side>,
    ): Map<String, Side> {
        if (newFiles.isEmpty()) return decisions
        val out = decisions.toMutableMap()
        for (e in newFiles) out[e.path] = Side.REMOTE
        return out
    }

    /** One line of the v1.9.0 preview: a file with its size(s) and both mtimes. */
    data class PreviewLine(
        val path: String,
        /** Local copy's size (null = no local copy). */
        val localSize: Long?,
        /** Remote copy's size (null = no remote copy). */
        val remoteSize: Long?,
        /** Local copy's mtime (null = no local copy). */
        val localMtimeMillis: Long?,
        /** Remote copy's mtime (null = no remote copy). */
        val remoteMtimeMillis: Long?,
    ) {
        /**
         * "↑ path（本地 12 KB · 2026-11-29 10:00 / Drive 10 KB ·
         * 2026-11-28 09:00）" — a side that has no copy renders as
         * "无". [prefix] is ↑ (upload) / ↓ (download) / ？ (deferred).
         */
        fun lineText(prefix: String): String = buildString {
            append(prefix).append(' ').append(path).append("（")
            append("本地 ").append(
                if (localSize != null) "${formatSize(localSize)} · ${formatTime(localMtimeMillis!!)}" else "无",
            )
            append(" / Drive ").append(
                if (remoteSize != null) "${formatSize(remoteSize)} · ${formatTime(remoteMtimeMillis!!)}" else "无",
            )
            append("）")
        }
    }

    /** v1.9.0: "12 KB" / "1.2 MB" — the same scale BundleLibrary uses. */
    fun formatSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(java.util.Locale.US, bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "%.0f KB".format(java.util.Locale.US, bytes / 1024.0)
        else -> "$bytes B"
    }

    /** v1.9.0: "2026-11-29 10:00" (0 or null = "无"). */
    fun formatTime(millis: Long?): String = if (millis == null || millis == 0L) "无" else
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(millis))

    /**
     * Preview of what [apply] would do (v1.8.0) — the sync screen
     * shows this above the apply button and refreshes it on EVERY
     * pick change WITHOUT re-running any diff or Drive fetch: the
     * manifests are already cached in the dialog, and this is pure
     * (it just calls [apply] and summarises it, no mutation).
     *
     * v1.9.0: every line now carries the file's size AND both
     * mtimes ([uploadLines] / [downloadLines] / [deferredLines]),
     * and the files that are new on Drive get their own list
     * ([driveNew] — remote-only files, downloaded by the merge
     * unless the user explicitly skipped one this time).
     */
    data class Preview(
        val upload: List<SyncManifest.Entry>,
        val download: List<SyncManifest.Entry>,
        val deferred: List<String>,
        val uploadBytes: Long,
        val downloadBytes: Long,
        val mergedFileCount: Int,
        /** v1.9.0: one line per uploaded file (size + both mtimes). */
        val uploadLines: List<PreviewLine> = emptyList(),
        /** v1.9.0: one line per downloaded file (size + both mtimes). */
        val downloadLines: List<PreviewLine> = emptyList(),
        /** v1.9.0: one line per deferred file (size + both mtimes). */
        val deferredLines: List<PreviewLine> = emptyList(),
        /** v1.9.0: files new on Drive (remote-only), with sizes. */
        val driveNew: List<SyncManifest.Entry> = emptyList(),
    ) {
        val uploadCount: Int get() = upload.size
        val downloadCount: Int get() = download.size
        val driveNewBytes: Long get() = driveNew.sumOf { it.size }
    }

    fun preview(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
        lastSynced: SyncManifest.Manifest?,
        decisions: Map<String, Side>,
    ): Preview {
        val applied = apply(local, remote, lastSynced, decisions)
        val l = local.byPath()
        val r = remote.byPath()
        fun lineFor(path: String): PreviewLine {
            val le = l[path]
            val re = r[path]
            return PreviewLine(
                path = path,
                localSize = le?.size,
                remoteSize = re?.size,
                localMtimeMillis = le?.mtimeMillis,
                remoteMtimeMillis = re?.mtimeMillis,
            )
        }
        return Preview(
            upload = applied.upload,
            download = applied.download,
            deferred = applied.deferred,
            uploadBytes = applied.upload.sumOf { it.size },
            downloadBytes = applied.download.sumOf { it.size },
            mergedFileCount = applied.mergedManifest.entries.size,
            uploadLines = applied.upload.map { lineFor(it.path) },
            downloadLines = applied.download.map { lineFor(it.path) },
            deferredLines = applied.deferred.map { lineFor(it) },
            driveNew = newOnDriveFiles(local, remote),
        )
    }
}
