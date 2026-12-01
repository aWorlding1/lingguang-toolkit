package com.lingguang.toolkit

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Per-job detailed logs (v1.2.0, Pro mode): every job keeps a full
 * timestamped log file under <files>/joblogs/<jobId>.log — each
 * download result, warnings, failures — viewable in JobLogActivity and
 * shareable/exportable as text. The log writer is a plain file append,
 * so the foreground service can write from any thread.
 */
object JobLogStore {
    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun dir(context: Context): File = File(context.filesDir, "joblogs").also { it.mkdirs() }

    fun file(context: Context, jobId: String): File = File(dir(context), "$jobId.log")

    @Synchronized
    fun append(context: Context, jobId: String, line: String) {
        runCatching {
            file(context, jobId).appendText(
                "[${timeFormat.format(Date())}] $line\n", Charsets.UTF_8,
            )
        }
    }

    fun read(context: Context, jobId: String): String {
        val f = file(context, jobId)
        return if (f.isFile) f.readText(Charsets.UTF_8) else ""
    }

    fun list(context: Context): List<File> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".log") }
            .orEmpty().sortedByDescending { it.lastModified() }

    fun delete(context: Context, jobId: String) {
        file(context, jobId).delete()
    }
}
