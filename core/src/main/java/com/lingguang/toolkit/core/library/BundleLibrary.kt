package com.lingguang.toolkit.core.library

import com.lingguang.toolkit.core.apk.ApkPackager
import java.io.File

/**
 * Bundle library + storage statistics (v1.2.0) — pure JVM logic over
 * the app's files dir, so it is unit-testable. The app module renders
 * the list; this object scans it.
 *
 * A bundle is a directory under <files>/bundles (one per extraction,
 * named "<segment>_<version>", e.g. "meizhuangdian_33"). Imported
 * bundles (from a local ZIP/folder) use the same layout with version
 * "1" when unknown. History (max 10, HistoryStore) is only a shortcut —
 * the library is the filesystem, so it also shows bundles whose
 * history entry already scrolled away.
 */
object BundleLibrary {

    data class BundleInfo(
        val dir: File,
        /** Display name: directory name with the trailing _<version> stripped. */
        val name: String,
        val version: String?,
        val files: Int,
        val bytes: Long,
        val modifiedMillis: Long,
        val cover: File?,
    )

    data class StorageStats(
        val bundleBytes: Long,
        val bundleCount: Int,
        val outputBytes: Long,
        val outputCount: Int,
        val totalBytes: Long,
    )

    /** All bundles under [bundlesDir], newest first. */
    fun scanBundles(bundlesDir: File): List<BundleInfo> {
        if (!bundlesDir.isDirectory) return emptyList()
        return bundlesDir.listFiles { f -> f.isDirectory }
            .orEmpty()
            .map { dir ->
                val files = dir.walkTopDown().filter { it.isFile }.toList()
                val (name, version) = splitName(dir.name)
                BundleInfo(
                    dir = dir,
                    name = name,
                    version = version,
                    files = files.size,
                    bytes = files.sumOf { it.length() },
                    modifiedMillis = dir.lastModified(),
                    cover = ApkPackager.findCover(dir),
                )
            }
            .sortedByDescending { it.modifiedMillis }
    }

    /** "<segment>_<version>" -> ("<segment>", "<version>"); no suffix -> (name, null). */
    fun splitName(dirName: String): Pair<String, String?> {
        val idx = dirName.lastIndexOf('_')
        if (idx <= 0) return dirName to null
        val tail = dirName.substring(idx + 1)
        return if (tail.all { it.isDigit() }) dirName.substring(0, idx) to tail
        else dirName to null
    }

    /**
     * Bundle version history (v1.2.0): re-extracting an app that already
     * exists keeps the old bundle instead of overwriting it. The first
     * extraction uses "<segment>_<version>"; a repeat gets
     * "<segment>_<version>_v2", then _v3, … — the old folders stay
     * untouched and the library lets the user pick which one to package.
     */
    fun versionedBundleDir(bundlesDir: File, segment: String, version: String?): File {
        val base = "${segment}_${version ?: "1"}"
        var dir = File(bundlesDir, base)
        if (!dir.exists()) return dir
        var n = 2
        while (true) {
            dir = File(bundlesDir, "${base}_v$n")
            if (!dir.exists()) return dir
            n++
        }
    }

    /** All kept versions of one segment, oldest first. */
    fun listVersions(bundlesDir: File, segment: String): List<File> {
        if (!bundlesDir.isDirectory) return emptyList()
        return bundlesDir.listFiles { f ->
            f.isDirectory && (f.name == segment || f.name.startsWith("${segment}_"))
        }.orEmpty().sortedBy { it.lastModified() }
    }

    /**
     * Duplicate detection (v1.2.0): an app is "already extracted" when a
     * bundle dir exists for its segment+version, or when any bundle's
     * _meta.json carries the same contentId. Returns the existing dir.
     */
    fun findExisting(
        bundlesDir: File,
        appName: String?,
        version: String?,
        contentId: String?,
    ): File? {
        if (!bundlesDir.isDirectory) return null
        val segment = com.lingguang.toolkit.core.extract.PackageNaming.deriveSegment(appName)
            ?: return null
        val byName = File(bundlesDir, "${segment}_${version ?: "1"}")
        if (byName.isDirectory) return byName
        if (contentId.isNullOrBlank()) return null
        for (dir in bundlesDir.listFiles { f -> f.isDirectory }.orEmpty()) {
            val meta = File(dir, "_meta.json")
            if (meta.isFile && meta.readText(Charsets.UTF_8).contains(contentId)) return dir
        }
        return null
    }

    /** Sizes of the bundles dir + the outputs dir (ZIPs/APKs). */
    fun storageStats(bundlesDir: File, outputsDir: File): StorageStats {
        val bundles = scanBundles(bundlesDir)
        val outputs = if (outputsDir.isDirectory) {
            outputsDir.listFiles { f -> f.isFile }.orEmpty()
        } else emptyArray()
        val outBytes = outputs.sumOf { it.length() }
        return StorageStats(
            bundleBytes = bundles.sumOf { it.bytes },
            bundleCount = bundles.size,
            outputBytes = outBytes,
            outputCount = outputs.size,
            totalBytes = bundles.sumOf { it.bytes } + outBytes,
        )
    }

    /** Recursive size of a directory (0 when missing). */
    fun dirSize(dir: File): Long =
        if (!dir.exists()) 0L
        else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
        bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "$bytes B"
    }
}
