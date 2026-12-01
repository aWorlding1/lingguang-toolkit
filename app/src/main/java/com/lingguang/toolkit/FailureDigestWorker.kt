package com.lingguang.toolkit

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.lingguang.toolkit.core.jobs.AuthorFailureHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Weekly failure digest (v1.9.0): a WorkManager periodic job (every
 * 7 days, scheduled alongside the daily batch by
 * ScheduledBatchScheduler) that posts ONE notification summarising
 * the authors STILL failing, with counts (core
 * AuthorFailureHistory.formatDigestText). When nobody is failing it
 * stays silent — no "all clear" push every week.
 *
 * The digest only runs while the scheduled batch is enabled (the
 * scheduler cancels it together with the batch); failures can only
 * accrue from batch runs in the first place.
 */
class FailureDigestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val history = AuthorFailureHistoryStore.load(applicationContext)
        val text = AuthorFailureHistory.formatDigestText(history)
            ?: return@withContext Result.success() // nothing to report — stay silent
        ScheduledBatchNotifier.notifyFailureDigest(applicationContext, text)
        Result.success()
    }
}
