package com.lingguang.toolkit.core.drive

import java.io.File
import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Incremental Drive sync manifest (v1.4.0) — pure logic, no Android
 * APIs, so the diff + conflict decisions are unit-testable.
 *
 * v1.3.0 uploaded the whole backup as one ZIP on every sync. That
 * re-uploads every bundle even when one small file changed. v1.4.0
 * keeps a per-file manifest (relative path, SHA-256, size, mtime) of
 * the same backup set DriveBackup already zips (bundles/ + profiles/
 * + presets/history/authors/settings blobs), stored on Drive as
 * `sync-manifest.json` next to the per-file uploads, and a copy of the
 * last synced manifest locally. A sync then:
 *
 *   1. builds the local manifest,
 *   2. fetches the remote manifest,
 *   3. diffs local vs remote vs last-synced and uploads/downloads
 *      ONLY the files whose SHA-256 differs (or that exist on one
 *      side only),
 *   4. uploads the new manifest and records it as last-synced.
 *
 * Conflict rule: the local side changed since the last sync AND the
 * remote side changed since the last sync (both diffs non-empty)
 * means the two phones edited the same backup independently — the
 * user picks [用 Drive 的] / [用本地的] / [合并：保留两边的新文件].
 * [decideConflict] reports that; [mergePlan] resolves the merge
 * choice per file by mtime (the newer file wins, either direction).
 *
 * The manifest JSON is deliberately the same shape as DriveBackup's
 * manifest.json (appVersion + createdMillis + files) extended with a
 * per-file entry object, so a reader can tell the two apart by the
 * presence of "entries".
 */
object SyncManifest {

    /** The manifest file's name inside the Drive backup folder. */
    const val REMOTE_MANIFEST_NAME = "sync-manifest.json"

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    data class Entry(
        /** Relative path inside the backup set, e.g. "bundles/x_33/index.html" or "presets.json". */
        val path: String,
        val sha256: String,
        val size: Long,
        val mtimeMillis: Long,
    )

    data class Manifest(
        val appVersion: String,
        val createdMillis: Long,
        val entries: List<Entry>,
    ) {
        fun byPath(): Map<String, Entry> = entries.associateBy { it.path }
        fun totalBytes(): Long = entries.sumOf { it.size }
    }

    data class Diff(
        /** Local files the remote side lacks, or whose content differs. */
        val upload: List<Entry>,
        /** Remote files the local side lacks, or whose content differs. */
        val download: List<Entry>,
        /** Paths present in [older] but in neither side's current set — deleted on one side. */
        val deletedLocally: List<String>,
        val deletedRemotely: List<String>,
    ) {
        val hasChanges: Boolean get() = upload.isNotEmpty() || download.isNotEmpty() ||
            deletedLocally.isNotEmpty() || deletedRemotely.isNotEmpty()
    }

    enum class ConflictKind {
        /** Nothing to decide — at most one side changed. */
        NONE,
        /** Only the remote side changed since the last sync. */
        REMOTE_ONLY,
        /** Only the local side changed since the last sync. */
        LOCAL_ONLY,
        /** Both sides changed since the last sync — ask the user. */
        BOTH,
    }

    data class ConflictInfo(
        val kind: ConflictKind,
        val localMillis: Long,
        val remoteMillis: Long,
        val localBytes: Long,
        val remoteBytes: Long,
        val localFiles: Int,
        val remoteFiles: Int,
        /**
         * v1.7.0: the both-sides-changed files, individually, for the
         * per-file conflict screen (core PerFileConflict). Empty
         * unless [kind] is BOTH.
         */
        val conflictedFiles: List<PerFileConflict.ConflictedFile> = emptyList(),
    )

    data class MergePlan(
        /** Local files to upload (local copy is newer). */
        val upload: List<Entry>,
        /** Remote files to download (remote copy is newer). */
        val download: List<Entry>,
    )

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /**
     * Build the manifest of the backup set: every file under
     * bundles/ + profiles/ in [filesDir], plus the [extraFiles] blobs
     * (name → raw bytes, e.g. "presets.json"). Extra blobs get
     * mtime = [nowMillis] (they have no file mtime of their own).
     */
    fun build(
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        appVersion: String,
        nowMillis: Long = System.currentTimeMillis(),
    ): Manifest {
        val entries = ArrayList<Entry>()
        fun addDir(dir: File, prefix: String) {
            if (!dir.isDirectory) return
            dir.walkTopDown().filter { it.isFile }.sorted().forEach { f ->
                entries.add(
                    Entry(
                        path = prefix + f.relativeTo(dir).invariantSeparatorsPath,
                        sha256 = sha256Hex(f.readBytes()),
                        size = f.length(),
                        mtimeMillis = f.lastModified(),
                    ),
                )
            }
        }
        addDir(File(filesDir, "bundles"), "bundles/")
        addDir(File(filesDir, "profiles"), "profiles/")
        for ((name, bytes) in extraFiles.entries.sortedBy { it.key }) {
            entries.add(Entry(name, sha256Hex(bytes), bytes.size.toLong(), nowMillis))
        }
        return Manifest(appVersion, nowMillis, entries.sortedBy { it.path })
    }

    /** Encode a manifest to its JSON text (what is stored on Drive). */
    fun encode(manifest: Manifest): String {
        val obj = buildJsonObject {
            put("appVersion", manifest.appVersion)
            put("createdMillis", manifest.createdMillis)
            put("entries", JsonArray(manifest.entries.map { e ->
                buildJsonObject {
                    put("path", e.path)
                    put("sha256", e.sha256)
                    put("size", e.size)
                    put("mtimeMillis", e.mtimeMillis)
                }
            }))
        }
        return json.encodeToString(JsonObject.serializer(), obj)
    }

    /** Parse manifest JSON (null when it is not a manifest). */
    fun decode(text: String): Manifest? = runCatching {
        val obj = json.parseToJsonElement(text).jsonObject
        val entries = obj["entries"]?.jsonArray?.mapNotNull { el ->
            val o = el.jsonObject
            val path = o["path"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val sha = o["sha256"]?.jsonPrimitive?.content ?: return@mapNotNull null
            Entry(
                path = path,
                sha256 = sha,
                size = o["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                mtimeMillis = o["mtimeMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        } ?: return null
        Manifest(
            appVersion = obj["appVersion"]?.jsonPrimitive?.content ?: "?",
            createdMillis = obj["createdMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
            entries = entries,
        )
    }.getOrNull()

    /**
     * Diff two manifests. A path is an upload when it exists locally
     * with a SHA the remote side doesn't have; a download when the
     * reverse holds. A path in [older] but in neither current set is
     * reported as deleted on the side that lost it (callers may delete
     * the other side's copy, or leave it — the app leaves it and only
     * reports it, so a sync never silently destroys a file).
     */
    fun diff(local: Manifest, remote: Manifest, older: Manifest? = null): Diff {
        val l = local.byPath()
        val r = remote.byPath()
        val upload = ArrayList<Entry>()
        val download = ArrayList<Entry>()
        for ((path, le) in l) {
            val re = r[path]
            if (re == null || re.sha256 != le.sha256) upload.add(le)
        }
        for ((path, re) in r) {
            val le = l[path]
            if (le == null || le.sha256 != re.sha256) download.add(re)
        }
        val deletedLocally = ArrayList<String>()
        val deletedRemotely = ArrayList<String>()
        if (older != null) {
            val o = older.byPath()
            for (path in o.keys) {
                val inLocal = l.containsKey(path)
                val inRemote = r.containsKey(path)
                if (!inLocal && inRemote) deletedLocally.add(path)
                if (inLocal && !inRemote) deletedRemotely.add(path)
            }
        }
        return Diff(upload, download, deletedLocally, deletedRemotely)
    }

    /**
     * The conflict decision for a sync, from the last-synced baseline
     * ([lastSynced] — null on a phone that never synced). Both sides
     * changed since the baseline → [ConflictKind.BOTH] (ask the user);
     * only one side changed → that side wins without asking; neither
     * changed → nothing to do. When there is no baseline at all, a
     * non-empty remote manifest against a non-empty local set counts
     * as BOTH (the two phones each have their own backup); an empty
     * local set against a remote manifest is REMOTE_ONLY (fresh phone
     * pulling the backup down), and vice versa.
     */
    fun decideConflict(
        local: Manifest,
        remote: Manifest?,
        lastSynced: Manifest?,
    ): ConflictInfo {
        if (remote == null) {
            return ConflictInfo(
                ConflictKind.LOCAL_ONLY, local.createdMillis, 0L,
                local.totalBytes(), 0L, local.entries.size, 0,
            )
        }
        if (lastSynced == null) {
            val kind = when {
                local.entries.isEmpty() && remote.entries.isNotEmpty() -> ConflictKind.REMOTE_ONLY
                remote.entries.isEmpty() && local.entries.isNotEmpty() -> ConflictKind.LOCAL_ONLY
                local.entries.isEmpty() && remote.entries.isEmpty() -> ConflictKind.NONE
                else -> {
                    // No baseline: compare content. Identical sets need
                    // no decision; anything else is a real divergence.
                    if (diff(local, remote).hasChanges) ConflictKind.BOTH else ConflictKind.NONE
                }
            }
            return ConflictInfo(
                kind, local.createdMillis, remote.createdMillis,
                local.totalBytes(), remote.totalBytes(),
                local.entries.size, remote.entries.size,
                conflictedFiles = if (kind == ConflictKind.BOTH) {
                    PerFileConflict.conflictedFiles(local, remote, lastSynced)
                } else {
                    emptyList()
                },
            )
        }
        val localChanged = diff(local, lastSynced).hasChanges
        val remoteChanged = diff(remote, lastSynced).hasChanges
        val kind = when {
            localChanged && remoteChanged -> ConflictKind.BOTH
            remoteChanged -> ConflictKind.REMOTE_ONLY
            localChanged -> ConflictKind.LOCAL_ONLY
            else -> ConflictKind.NONE
        }
        return ConflictInfo(
            kind, local.createdMillis, remote.createdMillis,
            local.totalBytes(), remote.totalBytes(),
            local.entries.size, remote.entries.size,
            // v1.7.0: the per-file screen needs the conflicted files
            // themselves (sizes + mtimes + same-mtime flag), not just
            // the whole-sync totals.
            conflictedFiles = if (kind == ConflictKind.BOTH) {
                PerFileConflict.conflictedFiles(local, remote, lastSynced)
            } else {
                emptyList()
            },
        )
    }

    /**
     * Resolve a BOTH conflict by merging: for every path that differs,
     * the copy with the newer mtime wins; paths that exist on one side
     * only are kept (uploaded or downloaded as needed). The caller
     * applies [upload]/[download] and then records the merged manifest.
     */
    fun mergePlan(local: Manifest, remote: Manifest): MergePlan {
        val l = local.byPath()
        val r = remote.byPath()
        val upload = ArrayList<Entry>()
        val download = ArrayList<Entry>()
        val paths = (l.keys + r.keys).toSortedSet()
        for (path in paths) {
            val le = l[path]
            val re = r[path]
            when {
                le == null -> download.add(re!!)
                re == null -> upload.add(le)
                le.sha256 != re.sha256 -> {
                    if (le.mtimeMillis >= re.mtimeMillis) upload.add(le) else download.add(re)
                }
            }
        }
        return MergePlan(upload, download)
    }

    /** The merged manifest after applying [plan]: the winning entry per path. */
    fun mergedManifest(local: Manifest, remote: Manifest, plan: MergePlan): Manifest {
        val byPath = HashMap<String, Entry>()
        for (e in local.entries) byPath[e.path] = e
        for (e in remote.entries) byPath[e.path] = e
        for (e in plan.upload) byPath[e.path] = e
        for (e in plan.download) byPath[e.path] = e
        return Manifest(
            appVersion = local.appVersion,
            createdMillis = System.currentTimeMillis(),
            entries = byPath.values.sortedBy { it.path },
        )
    }

    /**
     * The manifest to record after a PARTIAL sync (v1.10.0
     * hardening): baseline + only the transfers that actually
     * finished. A file whose transfer failed must NOT be recorded
     * as synced — the old code recorded the full result manifest
     * after skipping failed files, so the next sync saw the file
     * as already synced and never retried it (silent sync loss).
     * The failed paths stay at their baseline entry (or absent,
     * if never synced), so the next sync retries them.
     */
    fun partialManifest(
        lastSynced: Manifest?,
        completedUploads: List<Entry>,
        completedDownloads: List<Entry>,
        local: Manifest,
    ): Manifest {
        val byPath = HashMap<String, Entry>()
        lastSynced?.entries?.forEach { byPath[it.path] = it }
        for (e in completedUploads) byPath[e.path] = e
        for (e in completedDownloads) byPath[e.path] = e
        return Manifest(
            appVersion = local.appVersion,
            createdMillis = System.currentTimeMillis(),
            entries = byPath.values.sortedBy { it.path },
        )
    }

    /**
     * v1.11.0 — the manifest to upload to Drive after a PARTIAL sync:
     * the partial manifest PLUS the remote entries of downloads that
     * did not complete. Those files still exist on Drive — dropping
     * their entries from the remote manifest would orphan them: the
     * next sync reads the remote manifest to decide what to download,
     * so a file missing from it is never seen and never retried. That
     * is the gap the v1.10.0 partial fix left on the download leg: it
     * proved the upload retry (a failed upload stays at its baseline
     * entry) but the same silent loss happened to failed downloads
     * the moment the plain partial manifest was uploaded to Drive as
     * the remote manifest. The locally recorded last-synced manifest
     * stays the plain partial manifest (a failed download is NOT
     * recorded as synced locally) — only the Drive-side copy keeps
     * the entries. When a kept entry's path is already in the partial
     * manifest (the file changed on Drive since the baseline), the
     * remote entry wins: that is what is actually on Drive.
     */
    fun partialRemoteManifest(
        partial: Manifest,
        failedDownloadRemoteEntries: List<Entry>,
    ): Manifest {
        val byPath = partial.byPath().toMutableMap()
        for (e in failedDownloadRemoteEntries) byPath[e.path] = e
        return Manifest(
            appVersion = partial.appVersion,
            createdMillis = partial.createdMillis,
            entries = byPath.values.sortedBy { it.path },
        )
    }
}
