package com.lingguang.toolkit

import android.content.Context
import com.lingguang.toolkit.core.jobs.AuthorFailureHistory
import java.io.File

/**
 * Per-author failure history store (v1.7.0): one JSON file
 * (<files>/author-failure-history.json, core
 * AuthorFailureHistory's record format) updated by
 * ScheduledBatchWorker after every scheduled-batch run and read by
 * the run-log viewer ("失败" section per author) and by the worker
 * itself for the opt-in "下次先重试失败的作者" pass. Best-effort —
 * a history write failure must never fail the batch run.
 */
object AuthorFailureHistoryStore {

    fun file(context: Context): File = File(context.filesDir, "author-failure-history.json")

    fun load(context: Context): AuthorFailureHistory.History {
        val f = file(context)
        if (!f.isFile) return AuthorFailureHistory.empty()
        return runCatching {
            AuthorFailureHistory.decode(f.readText(Charsets.UTF_8))
        }.getOrNull() ?: AuthorFailureHistory.empty()
    }

    @Synchronized
    fun save(context: Context, history: AuthorFailureHistory.History) {
        runCatching {
            file(context).writeText(AuthorFailureHistory.encode(history), Charsets.UTF_8)
        }
    }

    /** Record one author's outcome from a run (null error = success). */
    @Synchronized
    fun record(context: Context, name: String, error: String?, nowMillis: Long = System.currentTimeMillis()) {
        save(context, AuthorFailureHistory.record(load(context), name, error, nowMillis))
    }
}
