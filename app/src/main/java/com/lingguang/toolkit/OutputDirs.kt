package com.lingguang.toolkit

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.lingguang.toolkit.core.compat.AllFilesAccessException
import java.io.File

/**
 * Output folders (v1.2.0, P0): every ZIP/APK the app produces goes to
 * the user-chosen folder and is listed in the app (LibraryActivity).
 *
 * Choices (AppSettings):
 *  - PRIVATE (default): <files>/output — always works, no permission.
 *  - DOWNLOADS: Downloads/灵光打包 — needs all-files access on API 30+;
 *    without the grant the app falls back to SAF per-file save.
 *  - SAF: a user-picked tree (ACTION_OPEN_DOCUMENT_TREE, persisted URI);
 *    files are written through DocumentFile.
 *
 * Publishing always stages to a temp file first (package/zip into
 * cache), then copies into place — so the SAF path needs no streaming
 * rewrite of the packager or the ZIP exporter.
 */
object OutputDirs {

    fun downloadsDir(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "灵光打包")

    /** The File-based output dir, or null when the choice is SAF. */
    fun fileOutputDir(context: Context): File? = when (AppSettings.getOutputChoice(context)) {
        AppSettings.OUTPUT_DOWNLOADS -> downloadsDir()
        AppSettings.OUTPUT_SAF -> null
        else -> File(context.filesDir, "output")
    }

    /** Where the outputs file view lists files from (SAF tree included). */
    fun listOutputs(context: Context): List<OutputFile> {
        val fileDir = fileOutputDir(context)
        if (fileDir != null) {
            if (fileDir.isDirectory) {
                val files = fileDir.listFiles { f -> f.isFile }.orEmpty()
                if (files.isNotEmpty()) {
                    return files.map { OutputFile(it.name, it.length(), it.lastModified(), it, null) }
                        .sortedByDescending { it.modifiedMillis }
                }
                // Empty via File: either the folder really is empty, or
                // scoped storage is hiding it (DOWNLOADS without the
                // all-files grant). Try MediaStore before giving up.
                if (AppSettings.getOutputChoice(context) == AppSettings.OUTPUT_DOWNLOADS) {
                    val viaStore = listViaMediaStore(context)
                    if (viaStore.isNotEmpty()) return viaStore
                }
                return emptyList()
            }
            // Not visible as a directory at all — MediaStore is the only
            // way the app's own Downloads files are reachable.
            if (AppSettings.getOutputChoice(context) == AppSettings.OUTPUT_DOWNLOADS) {
                return listViaMediaStore(context)
            }
            return emptyList()
        }
        val treeUri = AppSettings.getSafTreeUri(context)?.let { Uri.parse(it) } ?: return emptyList()
        val tree = DocumentFile.fromTreeUri(context, treeUri) ?: return emptyList()
        return tree.listFiles().filter { it.isFile && it.name != null }
            .map { OutputFile(it.name!!, it.length(), it.lastModified(), null, it.uri) }
            .sortedByDescending { it.modifiedMillis }
    }

    /**
     * MediaStore fallback (v1.3.0, scoped-storage rough edge): without
     * the all-files grant, Downloads/灵光打包 is unreadable through
     * File, but the app's OWN files are still visible via
     * MediaStore.Downloads (RELATIVE_PATH "Download/灵光打包/").
     * Returns OutputFiles addressed by content Uri (open/share/delete
     * already go through the Uri path in LibraryActivity).
     */
    private fun listViaMediaStore(context: Context): List<OutputFile> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.SIZE,
            MediaStore.Downloads.DATE_MODIFIED,
        )
        val out = mutableListOf<OutputFile>()
        runCatching {
            context.contentResolver.query(
                collection, projection,
                "${MediaStore.Downloads.RELATIVE_PATH} = ?",
                arrayOf("Download/灵光打包/"),
                null,
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    out += OutputFile(
                        name = c.getString(nameCol) ?: "文件",
                        size = c.getLong(sizeCol),
                        modifiedMillis = c.getLong(dateCol) * 1000,
                        file = null,
                        uri = ContentUris.withAppendedId(collection, id),
                    )
                }
            }
        }
        return out.sortedByDescending { it.modifiedMillis }
    }

    data class OutputFile(
        val name: String,
        val size: Long,
        val modifiedMillis: Long,
        val file: File?,
        val uri: Uri?,
    )

    /**
     * Publish a staged file under [name] into the chosen output folder.
     * Returns the File when the destination is file-based, or the
     * content Uri when it went through SAF. When the DOWNLOADS choice
     * lacks the all-files grant, the caller should have routed to SAF
     * per-file save instead — this throws to make that a loud failure.
     */
    fun publish(context: Context, staged: File, name: String): Published {
        return when (AppSettings.getOutputChoice(context)) {
            AppSettings.OUTPUT_SAF -> {
                val treeUri = AppSettings.getSafTreeUri(context)?.let { Uri.parse(it) }
                    ?: throw IllegalStateException("未选择输出文件夹")
                val tree = DocumentFile.fromTreeUri(context, treeUri)
                    ?: throw IllegalStateException("输出文件夹不可用")
                val mime = if (name.endsWith(".apk")) "application/vnd.android.package-archive"
                    else "application/zip"
                tree.findFile(name)?.delete()
                val doc = tree.createFile(mime, name)
                    ?: throw IllegalStateException("无法在输出文件夹创建 $name")
                context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                    staged.inputStream().use { it.copyTo(out) }
                } ?: throw IllegalStateException("无法写入 $name")
                Published(uri = doc.uri)
            }
            else -> {
                val dir = fileOutputDir(context)!!
                if (AppSettings.getOutputChoice(context) == AppSettings.OUTPUT_DOWNLOADS &&
                    !AllFilesAccess.isGranted(context)
                ) {
                    // v1.12.0: a typed failure, not a bare
                    // IllegalStateException — the UI tells it apart and
                    // surfaces it with a button to the grant flow.
                    throw AllFilesAccessException("未授予全部文件访问权限，无法写入下载目录")
                }
                dir.mkdirs()
                val dest = File(dir, name)
                staged.copyTo(dest, overwrite = true)
                Published(file = dest)
            }
        }
    }

    data class Published(val file: File? = null, val uri: Uri? = null)
}
