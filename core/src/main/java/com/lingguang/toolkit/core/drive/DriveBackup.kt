package com.lingguang.toolkit.core.drive

import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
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
 * Backup payload (v1.3.0) — pure ZIP build/restore, no Android APIs.
 *
 * One ZIP carries everything needed to move the toolkit to a new
 * phone (or to Google Drive — see DriveSync in the app module):
 *
 *   manifest.json        — { appVersion, createdMillis, files: [...] }
 *   bundles/            — every extracted bundle dir, as-is
 *   profiles/           — every exported author-homepage package
 *   presets.json         — packaging presets (JSON array)
 *   history.json         — recent-extraction history (raw store string)
 *   authors.json         — followed authors (raw store string)
 *   settings.json        — app settings snapshot (JSON object)
 *
 * The SharedPreferences-backed blobs (presets/history/authors/
 * settings) are passed in by the app as raw bytes — core never touches
 * SharedPreferences. Restore writes the files back and hands the blobs
 * to the app through [onExtraFile] so it can put them back into its
 * stores. A backup made by an older app version restores what it has
 * and skips what it doesn't (missing blobs are reported, not fatal).
 *
 * Path safety: entries are rejected unless their canonical path stays
 * inside the destination dir (a hostile ZIP cannot write outside it).
 */
object DriveBackup {

    const val MANIFEST_NAME = "manifest.json"
    const val PRESETS_NAME = "presets.json"
    const val HISTORY_NAME = "history.json"
    const val AUTHORS_NAME = "authors.json"
    const val SETTINGS_NAME = "settings.json"

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    data class Manifest(
        val appVersion: String,
        val createdMillis: Long,
        val files: List<String>,
    )

    data class RestoreReport(
        val restoredFiles: Int,
        val restoredExtras: List<String>,
        val skipped: List<String>,
    )

    /**
     * Build the backup ZIP from [filesDir] (bundles/ + profiles/) plus
     * the [extraFiles] map (name → raw bytes, e.g. "presets.json").
     */
    fun buildBackup(
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        outZip: File,
        appVersion: String,
        progress: (String) -> Unit = {},
    ): File {
        outZip.parentFile?.mkdirs()
        val listed = ArrayList<String>()
        ZipOutputStream(FileOutputStream(outZip).buffered()).use { zos ->
            fun addFile(file: File, entryName: String) {
                zos.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
                file.inputStream().use { it.copyTo(zos) }
                zos.closeEntry()
                listed.add(entryName)
            }
            fun addDir(dir: File, prefix: String) {
                if (!dir.isDirectory) return
                dir.walkTopDown().filter { it.isFile }.sorted().forEach { f ->
                    addFile(f, prefix + f.relativeTo(dir).invariantSeparatorsPath)
                }
            }
            addDir(File(filesDir, "bundles"), "bundles/")
            addDir(File(filesDir, "profiles"), "profiles/")
            for ((name, bytes) in extraFiles.entries.sortedBy { it.key }) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(bytes)
                zos.closeEntry()
                listed.add(name)
            }
            val manifest = buildJsonObject {
                put("appVersion", appVersion)
                put("createdMillis", System.currentTimeMillis())
                put("files", JsonArray(listed.map { JsonPrimitive(it) }))
            }
            zos.putNextEntry(ZipEntry(MANIFEST_NAME))
            zos.write(json.encodeToString(JsonObject.serializer(), manifest).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        progress("备份：${listed.size} 个文件 -> $outZip (${outZip.length()} bytes)")
        return outZip
    }

    /** Read the manifest out of a backup ZIP (null when it has none). */
    fun readManifest(zipFile: File): Manifest? = runCatching {
        ZipInputStream(zipFile.inputStream().buffered()).use { zin ->
            var entry: ZipEntry?
            while (zin.nextEntry.also { entry = it } != null) {
                if (entry!!.name == MANIFEST_NAME) {
                    val text = zin.readBytes().toString(Charsets.UTF_8)
                    val obj = json.parseToJsonElement(text).jsonObject
                    return Manifest(
                        appVersion = obj["appVersion"]?.jsonPrimitive?.content ?: "?",
                        createdMillis = obj["createdMillis"]?.jsonPrimitive?.longOrNull ?: 0L,
                        files = obj["files"]?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.content } ?: emptyList(),
                    )
                }
            }
        }
        null
    }.getOrNull()

    /**
     * Restore a backup ZIP into [filesDir]. File entries land under
     * filesDir (bundles/ + profiles/); the four *.json blobs are handed
     * to [onExtraFile] (name → bytes) for the app to store. Returns a
     * report of what landed, what was handed over, and what was skipped.
     */
    fun restoreBackup(
        zipFile: File,
        filesDir: File,
        onExtraFile: (String, ByteArray) -> Unit,
    ): RestoreReport {
        val restored = ArrayList<String>()
        val extras = ArrayList<String>()
        val skipped = ArrayList<String>()
        val base = filesDir.canonicalFile
        ZipInputStream(zipFile.inputStream().buffered()).use { zin ->
            var entry: ZipEntry?
            while (zin.nextEntry.also { entry = it } != null) {
                val e = entry!!
                if (e.isDirectory) continue
                val name = e.name
                val bytes = zin.readBytes()
                when {
                    name == MANIFEST_NAME -> Unit // manifest is metadata, not content
                    name in setOf(PRESETS_NAME, HISTORY_NAME, AUTHORS_NAME, SETTINGS_NAME) -> {
                        onExtraFile(name, bytes)
                        extras.add(name)
                    }
                    name.startsWith("bundles/") || name.startsWith("profiles/") -> {
                        val dest = File(base, name)
                        if (!dest.canonicalFile.path.startsWith(base.path)) {
                            skipped.add(name)
                            continue
                        }
                        dest.parentFile?.mkdirs()
                        dest.writeBytes(bytes)
                        restored.add(name)
                    }
                    else -> skipped.add(name)
                }
            }
        }
        return RestoreReport(restored.size, extras, skipped)
    }
}
