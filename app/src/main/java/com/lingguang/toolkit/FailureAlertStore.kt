package com.lingguang.toolkit

import android.content.Context
import com.lingguang.toolkit.core.jobs.FailureAlertAck
import java.io.File

/**
 * Failure-alert acknowledgement + snooze store (v1.9.0): one JSON
 * file (<files>/failure-alert-state.json, core FailureAlertAck's
 * record format). Best-effort — a write failure must never fail a
 * batch run or a notification action.
 *
 * - "知道了" (acknowledge): this streak never alerts again;
 * - "稍后提醒" (snooze): the next scheduled run re-alerts if the
 *   author is still failing (the worker consumes the flag when it
 *   fires, so one snooze buys exactly one re-alert).
 */
object FailureAlertStore {

    fun file(context: Context): File = File(context.filesDir, "failure-alert-state.json")

    fun load(context: Context): FailureAlertAck.State {
        val f = file(context)
        if (!f.isFile) return FailureAlertAck.empty()
        return runCatching {
            FailureAlertAck.decode(f.readText(Charsets.UTF_8))
        }.getOrNull() ?: FailureAlertAck.empty()
    }

    @Synchronized
    fun save(context: Context, state: FailureAlertAck.State) {
        runCatching {
            file(context).writeText(FailureAlertAck.encode(state), Charsets.UTF_8)
        }
    }

    /** "知道了": dismiss this streak's alert for good. */
    @Synchronized
    fun acknowledge(context: Context, author: String, consecutive: Int) {
        save(context, FailureAlertAck.acknowledge(load(context), author, consecutive))
    }

    /** "稍后提醒": re-alert on the next scheduled run if still failing. */
    @Synchronized
    fun snooze(context: Context, author: String) {
        save(context, FailureAlertAck.snooze(load(context), author))
    }
}
