package com.lingguang.toolkit.core.drive

/**
 * Delete propagation for the incremental Drive sync (v1.5.0) — pure
 * decision logic, no Android APIs, so the rule is unit-testable.
 *
 * v1.4.0 never applied deletions: a file deleted on one side was
 * reported and left alone on the other. v1.5.0 adds an OPT-IN setting
 * (off by default): when it is on, the next sync deletes the other
 * side's copy — but only when the deletion is unambiguous:
 *
 * - The path was in the last-synced manifest (the baseline). A path
 *   that was never synced is not a deletion, it is a new file the
 *   other side hasn't seen yet.
 * - The side that still HAS the file has not modified it since the
 *   baseline (same SHA-256): the file is simply gone on one side.
 * - The file was deleted on BOTH sides: nothing to do.
 * - The file was modified on one side and deleted on the other: that
 *   is a conflict — no deletion, it is reported so the user can decide
 *   (the sync itself keeps both copies).
 *
 * Only real files propagate (bundles/ + profiles/). The four extra
 * blobs (presets.json / history.json / authors.json / settings.json)
 * are settings snapshots, not user files — deleting one must never
 * wipe the other side's settings, so they are never in a plan.
 *
 * The caller (DriveSyncActivity) computes the plan BEFORE the sync,
 * shows exactly what will be deleted on each side, and only runs the
 * sync with the plan after the user confirms [确认删除].
 */
object DeletePropagation {

    data class DeleteEntry(
        val path: String,
        val size: Long,
        /** v1.9.0: the surviving copy's mtime (0 = unknown). */
        val mtimeMillis: Long = 0L,
    )

    data class Conflict(
        val path: String,
        /** e.g. "本机已修改，Drive 上已删除" — shown to the user. */
        val reason: String,
    )

    data class Plan(
        /** Files deleted locally → delete their Drive copies. */
        val deleteOnDrive: List<DeleteEntry>,
        /** Files deleted on Drive → delete the local copies. */
        val deleteLocally: List<DeleteEntry>,
        /** Modified-on-one-side + deleted-on-the-other: no deletion. */
        val conflicts: List<Conflict>,
    ) {
        val isEmpty: Boolean get() = deleteOnDrive.isEmpty() && deleteLocally.isEmpty()
        val hasConflicts: Boolean get() = conflicts.isNotEmpty()
        val totalDeletions: Int get() = deleteOnDrive.size + deleteLocally.size
        /** v1.9.0: total bytes that would be deleted on Drive. */
        val deleteOnDriveBytes: Long get() = deleteOnDrive.sumOf { it.size }
        /** v1.9.0: total bytes that would be deleted locally. */
        val deleteLocallyBytes: Long get() = deleteLocally.sumOf { it.size }
        /** v1.9.0: total bytes that would be deleted on both sides. */
        val totalBytes: Long get() = deleteOnDriveBytes + deleteLocallyBytes

        /**
         * v1.9.0: what this plan would do, as the confirmation text
         * the sync screen shows BEFORE anything is deleted — one
         * section per side (each file with its size and mtime, plus
         * the side's total), then the never-deleted conflicts, then
         * the grand total. Pure: the same plan always formats the
         * same text. An empty plan formats as "没有要删除的文件".
         */
        fun formatPreviewText(): String = buildString {
            if (isEmpty && conflicts.isEmpty()) {
                append("没有要删除的文件。")
                return@buildString
            }
            if (deleteOnDrive.isNotEmpty()) {
                append("将在 Drive 上删除 ${deleteOnDrive.size} 个文件（共 ${formatSize(deleteOnDriveBytes)}）：\n")
                for (e in deleteOnDrive) append("· ${e.path}（${formatSize(e.size)} · ${formatTime(e.mtimeMillis)}）\n")
            }
            if (deleteLocally.isNotEmpty()) {
                append("将在本机删除 ${deleteLocally.size} 个文件（共 ${formatSize(deleteLocallyBytes)}）：\n")
                for (e in deleteLocally) append("· ${e.path}（${formatSize(e.size)} · ${formatTime(e.mtimeMillis)}）\n")
            }
            if (hasConflicts) {
                append("\n另外 ${conflicts.size} 个文件一边改过、一边删了，不会被删除：\n")
                for (c in conflicts) append("· ${c.path}（${c.reason}）\n")
            }
            if (!isEmpty) {
                append("\n总计删除 $totalDeletions 个文件（${formatSize(totalBytes)}）。确认后才开始同步并执行以上删除。")
            }
        }
    }

    /** v1.9.0: "12 KB" / "1.2 MB" — the same scale BundleLibrary uses. */
    fun formatSize(bytes: Long): String = when {
        bytes >= 1024 * 1024 -> "%.1f MB".format(java.util.Locale.US, bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "%.0f KB".format(java.util.Locale.US, bytes / 1024.0)
        else -> "$bytes B"
    }

    /** v1.9.0: "2026-11-29 10:00" (0 = "未知时间"). */
    fun formatTime(millis: Long): String = if (millis == 0L) "未知时间" else
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
            .format(java.util.Date(millis))

    fun plan(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest?,
        lastSynced: SyncManifest.Manifest?,
        enabled: Boolean,
    ): Plan {
        val empty = Plan(emptyList(), emptyList(), emptyList())
        if (!enabled) return empty
        // Without a baseline (or without a remote manifest) a missing
        // file cannot be told apart from a file that was never synced —
        // deleting would destroy data, so the plan is empty.
        if (remote == null || lastSynced == null) return empty
        val baseline = lastSynced.byPath()
        val l = local.byPath()
        val r = remote.byPath()
        val onDrive = ArrayList<DeleteEntry>()
        val locally = ArrayList<DeleteEntry>()
        val conflicts = ArrayList<Conflict>()
        for ((path, base) in baseline) {
            if (!isDeletablePath(path)) continue
            val inLocal = l[path]
            val inRemote = r[path]
            if (inLocal == null && inRemote == null) {
                // Deleted on both sides — nothing to do.
                continue
            }
            if (inLocal == null) {
                // Deleted locally. The remote copy is still there
                // (the both-null case continued above).
                val remoteEntry = inRemote ?: continue
                if (remoteEntry.sha256 == base.sha256) {
                    // Deleted locally, untouched on Drive → delete on Drive.
                    onDrive.add(DeleteEntry(path, remoteEntry.size, remoteEntry.mtimeMillis))
                } else {
                    // Modified on Drive, deleted locally → conflict.
                    conflicts.add(Conflict(path, "Drive 上已修改，本机已删除"))
                }
                continue
            }
            if (inRemote == null) {
                if (inLocal.sha256 == base.sha256) {
                    // Deleted on Drive, untouched locally → delete locally.
                    locally.add(DeleteEntry(path, inLocal.size, inLocal.mtimeMillis))
                } else {
                    // Modified locally, deleted on Drive → conflict.
                    conflicts.add(Conflict(path, "本机已修改，Drive 上已删除"))
                }
                continue
            }
            // Present on both sides: a content difference is a
            // normal sync diff, not a deletion.
        }
        return Plan(
            deleteOnDrive = onDrive.sortedBy { it.path },
            deleteLocally = locally.sortedBy { it.path },
            conflicts = conflicts.sortedBy { it.path },
        )
    }

    /** Only real files under bundles/ or profiles/ propagate deletions. */
    fun isDeletablePath(path: String): Boolean =
        path.startsWith("bundles/") || path.startsWith("profiles/")
}
