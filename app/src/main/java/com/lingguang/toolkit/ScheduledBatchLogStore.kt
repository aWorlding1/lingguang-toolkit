package com.lingguang.toolkit

import android.content.Context
import com.lingguang.toolkit.core.jobs.ScheduledBatchRunLog
import java.io.File

/**
 * Per-run detail logs for the scheduled batch (v1.5.0, Pro mode):
 * every run writes one <startedMillis>.json under
 * <files>/scheduled-batch-logs/ (core ScheduledBatchRunLog's record
 * format — authors checked, new apps, packaged, failed + why,
 * start/end, duration). The last 20 runs are kept; older files are
 * pruned on save. Viewable in ScheduledBatchLogActivity and shareable
 * as text.
 */
object ScheduledBatchLogStore {
    private const val MAX_RUNS = 20

    fun dir(context: Context): File =
        File(context.filesDir, "scheduled-batch-logs").also { it.mkdirs() }

    @Synchronized
    fun save(context: Context, record: ScheduledBatchRunLog.RunRecord): File {
        val file = File(dir(context), "${record.startedMillis}.json")
        file.writeText(ScheduledBatchRunLog.encode(record), Charsets.UTF_8)
        prune(context)
        return file
    }

    fun list(context: Context): List<ScheduledBatchRunLog.RunRecord> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") }
            .orEmpty()
            .sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0L }
            .mapNotNull { runCatching { ScheduledBatchRunLog.decode(it.readText(Charsets.UTF_8)) }.getOrNull() }

    fun formattedText(context: Context, startedMillis: Long): String {
        val record = list(context).firstOrNull { it.startedMillis == startedMillis } ?: return ""
        return ScheduledBatchRunLog.formatText(record)
    }

    fun delete(context: Context, startedMillis: Long) {
        File(dir(context), "$startedMillis.json").delete()
    }

    private fun prune(context: Context) {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") }
            .orEmpty()
            .sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0L }
        files.drop(MAX_RUNS).forEach { it.delete() }
    }
}
