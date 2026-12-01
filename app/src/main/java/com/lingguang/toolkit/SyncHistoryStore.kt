package com.lingguang.toolkit

import android.content.Context
import com.lingguang.toolkit.core.drive.SyncHistory
import java.io.File

/**
 * Sync-history store (v1.6.0): the last 50 sync events (which files
 * changed, when, in which direction up/down, plus merges and
 * conflicts deferred) as <startedMillis>.json under
 * <files>/sync-history/ (core SyncHistory's record format). Written
 * by both manual and auto syncs (DriveSync.syncNow records every
 * run); viewable from the sync screen and shareable as text.
 */
object SyncHistoryStore {
    private const val MAX_EVENTS = 50

    fun dir(context: Context): File =
        File(context.filesDir, "sync-history").also { it.mkdirs() }

    @Synchronized
    fun record(context: Context, event: SyncHistory.Event): File {
        val file = File(dir(context), "${event.startedMillis}.json")
        file.writeText(SyncHistory.encode(event), Charsets.UTF_8)
        prune(context)
        return file
    }

    fun list(context: Context): List<SyncHistory.Event> =
        dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") }
            .orEmpty()
            .sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0L }
            .mapNotNull { runCatching { SyncHistory.decode(it.readText(Charsets.UTF_8)) }.getOrNull() }

    fun formattedAllText(context: Context): String =
        SyncHistory.formatAllText(list(context))

    private fun prune(context: Context) {
        val files = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".json") }
            .orEmpty()
            .sortedByDescending { it.nameWithoutExtension.toLongOrNull() ?: 0L }
        files.drop(MAX_EVENTS).forEach { it.delete() }
    }
}
