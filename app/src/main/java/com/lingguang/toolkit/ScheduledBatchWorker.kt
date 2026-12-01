package com.lingguang.toolkit

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.LinkCleaner
import com.lingguang.toolkit.core.extract.Recheck
import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.jobs.ScheduledBatch
import com.lingguang.toolkit.core.jobs.ScheduledBatchRunLog
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Scheduled nightly batch (v1.4.0, Pro): a WorkManager periodic job
 * the user schedules at a chosen time (default 02:00, time picker in
 * Pro settings). One run:
 *
 *   1. re-checks every followed author whose last check is older than
 *      their own re-check interval (core ScheduledBatch.dueAuthors —
 *      the batch respects the same interval the 15-min re-check uses);
 *   2. extracts any new apps and packages them with the active
 *      preset (enqueued into the same BatchService queue the UI uses,
 *      so the download-concurrency setting applies — the Extractor
 *      inside BatchService reads it);
 *   3. posts ONE summary notification ("X 个新应用，Y 个已打包，
 *      Z 个失败"). The summary is also saved to AppSettings so the
 *      user can see the last run even when the notification
 *      permission was denied.
 *
 * Metered data: the WorkManager constraint is UNMETERED by default,
 * so the system won't even start the worker on a metered network;
 * the worker double-checks at runtime (defence in depth — a
 * constraint can be satisfied at schedule time and the network can
 * change before the run).
 *
 * POST_NOTIFICATIONS handling matches the v1.3.0 pattern
 * (AuthorRecheck.canPostNotifications): when denied, the worker
 * still does the work and records the summary in-app — no push.
 *
 * The worker waits for the enqueued jobs to finish (polling the
 * shared queue, up to ~9 minutes) so the summary counts real
 * outcomes. Jobs still running when the wait expires keep running in
 * BatchService; they are counted as failed in this run's summary
 * (the queue card shows their real outcome later).
 */
class ScheduledBatchWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val ctx = applicationContext
        val startedMillis = System.currentTimeMillis()
        val manual = inputData.getBoolean("manual", false)
        // v1.6.0: "仅重试失败的" — re-run ONLY the failed authors/apps
        // of one earlier run (its startedMillis is the run id).
        val retryRunId = inputData.getLong("retry_run_id", -1L)
        val retryMode = retryRunId > 0
        val retryJobs = if (retryMode) {
            ScheduledBatchLogStore.list(ctx)
                .firstOrNull { it.startedMillis == retryRunId }
                ?.let { com.lingguang.toolkit.core.jobs.BatchRetry.retryJobs(it) }
                ?: emptyList()
        } else {
            emptyList()
        }
        val trigger = if (manual) "manual" else "scheduled"
        val requireUnmetered = AppSettings.isScheduledBatchRequireUnmetered(ctx)
        val requireCharging = AppSettings.isScheduledBatchRequireCharging(ctx)
        if (!ScheduledBatch.shouldRun(
                AppSettings.isScheduledBatchEnabled(ctx) || manual || retryMode,
                isNetworkMetered(ctx),
                requireUnmetered,
                isCharging(ctx),
                requireCharging,
            )
        ) {
            return@withContext Result.success()
        }
        val authors = FollowedAuthorsStore.load(ctx)
        // v1.6.0: retry mode only re-checks the failed authors —
        // successes are never re-run.
        val retryAuthorTokens = retryJobs.mapNotNull { it.authorToken }.toSet()
        val dueUnordered = if (retryMode) {
            authors.filter { it.token in retryAuthorTokens }
                .map { ScheduledBatch.AuthorDue(it.token, it.lastCheckMillis, it.checkIntervalMinutes) }
        } else {
            ScheduledBatch.dueAuthors(
                authors.map {
                    ScheduledBatch.AuthorDue(it.token, it.lastCheckMillis, it.checkIntervalMinutes)
                },
                System.currentTimeMillis(),
            )
        }
        // v1.7.0: opt-in "下次先重试失败的作者" — transient-failed
        // authors are re-checked FIRST (before the normal due-author
        // pass); permanent failures never move up (BatchRetry
        // .isTransient). OFF by default = the v1.6.0 order.
        val due = if (!retryMode && AppSettings.isScheduledBatchRetryFailedFirst(ctx)) {
            val history = AuthorFailureHistoryStore.load(ctx)
            val displayNameOf = { token: String ->
                authors.firstOrNull { it.token == token }
                    ?.nickName?.takeIf { it.isNotBlank() } ?: token
            }
            val order = com.lingguang.toolkit.core.jobs.AuthorFailureHistory.failedFirstOrder(
                dueUnordered.map { displayNameOf(it.token) }, history,
            )
            val orderIndex = order.withIndex().associate { it.value to it.index }
            dueUnordered.sortedBy { orderIndex[displayNameOf(it.token)] ?: Int.MAX_VALUE }
        } else {
            dueUnordered
        }
        val dueSet = due.map { it.token }.toSet()
        var newApps = 0
        var packaged = 0
        var failed = 0
        // v1.5.0: per-run detail log — which authors were checked,
        // which apps were new/packaged, which failed and why.
        val authorChecks = ArrayList<ScheduledBatchRunLog.AuthorCheck>()
        val packagedNames = ArrayList<String>()
        val failures = ArrayList<ScheduledBatchRunLog.AppFailure>()
        val jobIds = ArrayList<String>()
        val jobLabels = HashMap<String, String>()
        val jobUrls = HashMap<String, String>()
        val extractor = Extractor(
            client = Extractor.defaultClient(AppSettings.getConcurrency(ctx)),
            progress = {},
        )
        // v1.6.0: in retry mode, standalone failed apps (packaging
        // failures with a known share URL) are re-enqueued directly —
        // they are not new apps, so they don't count in newApps, only
        // in the packaged/failed outcome below.
        for (retry in retryJobs) {
            val url = retry.shareUrl ?: continue
            if (LinkCleaner.clean(url).kind != LinkCleaner.Kind.SINGLE) continue
            val rec = BatchService.enqueue(
                ctx,
                JobQueue.JobSpec(
                    label = retry.displayName,
                    kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                    input = url,
                    presetName = AppSettings.getPresetName(ctx),
                ),
            )
            jobIds.add(rec.id)
            jobLabels[rec.id] = retry.displayName
            jobUrls[rec.id] = url
        }
        for (author in authors) {
            if (author.token !in dueSet) continue
            val displayName = author.nickName?.takeIf { it.isNotBlank() } ?: author.token
            // v1.6.0: per-author retry with backoff — 2 retries (30s,
            // then 2min) on transient failures; permanent failures
            // (4xx, bad link) fail fast without retries.
            var profile: com.lingguang.toolkit.core.extract.ProfileData? = null
            var lastError: Exception? = null
            var attempts = 0
            for (attempt in 1..com.lingguang.toolkit.core.jobs.BatchRetry.MAX_RETRIES + 1) {
                attempts = attempt
                try {
                    profile = extractor.fetchProfile(author.token)
                    break
                } catch (e: Exception) {
                    lastError = e
                    if (attempt <= com.lingguang.toolkit.core.jobs.BatchRetry.MAX_RETRIES &&
                        com.lingguang.toolkit.core.jobs.BatchRetry.isTransient(e.message)
                    ) {
                        delay(com.lingguang.toolkit.core.jobs.BatchRetry.backoffMillis(attempt))
                    } else {
                        break
                    }
                }
            }
            val fetched = profile
            if (fetched == null) {
                val e = lastError
                // v1.7.0: the exact failure WITH its cause (exception
                // class + message) in the run log — a bare message is
                // not diagnosable on the phone.
                val cause = e?.let { "${it.javaClass.simpleName}: ${it.message ?: "未知错误"}" } ?: "未知错误"
                failed++
                authorChecks.add(
                    ScheduledBatchRunLog.AuthorCheck(
                        displayName, emptyList(),
                        error = cause,
                        token = author.token,
                        attempts = attempts,
                    ),
                )
                failures.add(ScheduledBatchRunLog.AppFailure(displayName, "作者主页拉取失败：$cause"))
                continue
            }
            try {
                val outcome = Recheck.evaluate(author.knownIds, fetched.apps)
                FollowedAuthorsStore.updateKnown(
                    ctx, author.token, outcome.mergedKnownIds,
                    System.currentTimeMillis(),
                )
                authorChecks.add(
                    ScheduledBatchRunLog.AuthorCheck(
                        displayName,
                        outcome.newApps.map { it.appName ?: it.contentId ?: "新应用" },
                        token = author.token,
                        attempts = attempts,
                    ),
                )
                for (app in outcome.newApps) {
                    newApps++
                    val label = app.appName ?: "新应用"
                    val url = "https://www.lingguang.com/share/${app.contentId}"
                    if (LinkCleaner.clean(url).kind != LinkCleaner.Kind.SINGLE) {
                        failed++
                        failures.add(ScheduledBatchRunLog.AppFailure(label, "分享链接解析失败"))
                        continue
                    }
                    val rec = BatchService.enqueue(
                        ctx,
                        JobQueue.JobSpec(
                            label = label,
                            kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                            input = url,
                            presetName = AppSettings.getPresetName(ctx),
                        ),
                    )
                    jobIds.add(rec.id)
                    jobLabels[rec.id] = label
                    jobUrls[rec.id] = url
                }
            } catch (e: Exception) {
                // One author's failure must not kill the whole night's run.
                // v1.7.0: exact cause (class + message) in the run log.
                val cause = "${e.javaClass.simpleName}: ${e.message ?: "未知错误"}"
                failed++
                authorChecks.add(
                    ScheduledBatchRunLog.AuthorCheck(
                        displayName, emptyList(),
                        error = cause,
                        token = author.token,
                        attempts = attempts,
                    ),
                )
                failures.add(ScheduledBatchRunLog.AppFailure(displayName, "作者主页拉取失败：$cause"))
            }
        }
        // Wait for the enqueued jobs to reach a terminal state.
        val deadline = System.currentTimeMillis() + 9 * 60_000L
        while (System.currentTimeMillis() < deadline) {
            val states = jobIds.mapNotNull { BatchService.queue.find(it)?.state }
            if (states.isNotEmpty() && states.all { it != JobQueue.State.QUEUED && it != JobQueue.State.RUNNING && it != JobQueue.State.PAUSED }) {
                break
            }
            if (states.isEmpty()) break
            delay(2_000)
        }
        for (id in jobIds) {
            val job = BatchService.queue.find(id)
            val label = jobLabels[id] ?: "新应用"
            when (job?.state) {
                JobQueue.State.DONE -> {
                    packaged++
                    packagedNames.add(label)
                }
                else -> {
                    failed++
                    val reason = when (job?.state) {
                        JobQueue.State.FAILED -> job.error ?: "打包失败"
                        JobQueue.State.CANCELLED -> "任务被取消"
                        null -> "任务记录丢失"
                        else -> "9 分钟内未完成（仍在队列里跑，稍后看任务卡片）"
                    }
                    failures.add(
                        ScheduledBatchRunLog.AppFailure(label, reason, shareUrl = jobUrls[id]),
                    )
                }
            }
        }
        val summary = if (newApps == 0 && failed == 0) {
            ScheduledBatch.formatSummaryEmpty(due.size)
        } else {
            ScheduledBatch.formatSummary(newApps, packaged, failed)
        }
        AppSettings.setLastScheduledBatch(ctx, summary)
        ScheduledBatchLogStore.save(
            ctx,
            ScheduledBatchRunLog.RunRecord(
                startedMillis = startedMillis,
                endedMillis = System.currentTimeMillis(),
                trigger = trigger,
                authorsChecked = authorChecks,
                packaged = packagedNames,
                failed = failures,
            ),
        )
        // v1.7.0: per-author failure history — the run-log viewer's
        // "失败" dashboard and the next run's failed-first pass
        // (opt-in). A success resets the consecutive counter; a
        // failure carries the exact cause.
        // v1.8.0: one load + one save (same data as the old per-check
        // record loop), then alert exactly the authors that JUST
        // crossed 3 consecutive failures this run — one alert per
        // author per streak, never a repeat for the same streak.
        // v1.9.0: the threshold is adjustable in Pro settings
        // (global, default 3 — AppSettings.getFailureAlertThreshold),
        // and the alert respects the user's answers on the
        // notification itself (core FailureAlertAck): "知道了"
        // silences the streak for good, "稍后提醒" re-alerts on the
        // next run if the author is still failing (the snooze flag
        // is consumed when it fires, so one snooze buys exactly one
        // re-alert).
        val threshold = AppSettings.getFailureAlertThreshold(ctx)
        val historyBefore = AuthorFailureHistoryStore.load(ctx)
        var history = historyBefore
        for (check in authorChecks) {
            history = com.lingguang.toolkit.core.jobs.AuthorFailureHistory
                .record(history, check.name, check.error, startedMillis)
        }
        AuthorFailureHistoryStore.save(ctx, history)
        val newlyCrossed = com.lingguang.toolkit.core.jobs.AuthorFailureHistory
            .newlyAtThreshold(historyBefore, history, threshold)
            .map { it.name }.toSet()
        var alertState = FailureAlertStore.load(ctx)
        for (author in history.failingAuthors) {
            val should = com.lingguang.toolkit.core.jobs.FailureAlertAck.shouldAlert(
                author.name, author.consecutiveFailures, threshold,
                newlyCrossed = author.name in newlyCrossed, state = alertState,
            )
            if (!should) continue
            ScheduledBatchNotifier.notifyFailureAlert(
                ctx, author.name, author.lastError, startedMillis,
                threshold = threshold, consecutive = author.consecutiveFailures,
            )
            alertState = com.lingguang.toolkit.core.jobs.FailureAlertAck
                .consumeSnooze(alertState, author.name)
        }
        FailureAlertStore.save(ctx, alertState)
        ScheduledBatchNotifier.notify(ctx, summary, startedMillis)
        Result.success()
    }

    companion object {
        fun isNetworkMetered(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            return cm.isActiveNetworkMetered
        }

        /** v1.5.0: is the phone charging right now (BatteryManager). */
        fun isCharging(context: Context): Boolean {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
                ?: return false
            return bm.isCharging
        }
    }
}

object ScheduledBatchNotifier {
    private const val CHANNEL_ID = "scheduled_batch"
    private const val CHANNEL_NAME = "定时批量"
    private const val NOTIF_ID = 2001

    /**
     * v1.6.0: the summary notification carries an action that opens
     * the run log directly (PendingIntent to ScheduledBatchLogActivity
     * for this run id). POST_NOTIFICATIONS denied → the run still
     * happened and the log is saved in-app (graceful degradation,
     * same as v1.4.0/v1.5.0).
     */
    fun notify(context: Context, summary: String, runId: Long = 0L) {
        if (!AuthorRecheck.canPostNotifications(context)) return // degrade: in-app summary only
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "定时批量完成后的汇总" },
            )
        }
        val logIntent = Intent(context, ScheduledBatchLogActivity::class.java).apply {
            putExtra(ScheduledBatchLogActivity.EXTRA_RUN_ID, runId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, runId.hashCode(), logIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("定时批量完成")
            .setContentText(summary)
            .setContentIntent(pending)
            .addAction(0, "查看运行记录", pending)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, notification)
    }

    /**
     * v1.8.0: one alert per author per failure streak — fired only
     * when the author JUST reached 3 consecutive failures (the
     * worker computes that with AuthorFailureHistory
     * .newlyAtThreshold, so a streak that stays at 3+ never
     * re-alerts, and a success resets the streak so the next
     * 3-streak alerts again). Content intent + "查看运行记录"
     * action both open the run log for [runId]. Notifications
     * denied → silent return (the in-app failure dashboard already
     * shows it — same graceful degradation as notify()).
     *
     * v1.9.0: the threshold is adjustable ([threshold], default 3 —
     * the title says the real number), and the notification carries
     * two action buttons (FailureAlertReceiver): "知道了" dismisses
     * this streak's alert for good, "稍后提醒" re-alerts on the
     * next scheduled run if the author is still failing.
     */
    fun notifyFailureAlert(
        context: Context,
        authorName: String,
        lastError: String,
        runId: Long,
        threshold: Int = 3,
        consecutive: Int = threshold,
    ) {
        if (!AuthorRecheck.canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channelId = "batch_failure_alert"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "定时批量失败提醒", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "作者连续失败达到提醒阈值时的提醒" },
            )
        }
        val logIntent = Intent(context, ScheduledBatchLogActivity::class.java).apply {
            putExtra(ScheduledBatchLogActivity.EXTRA_RUN_ID, runId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, runId.hashCode(), logIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notificationId = 3000 + (authorName.hashCode() and 0xFFFF)
        fun actionPending(action: String): PendingIntent {
            val intent = Intent(context, FailureAlertReceiver::class.java).apply {
                this.action = action
                putExtra(FailureAlertReceiver.EXTRA_AUTHOR, authorName)
                putExtra(FailureAlertReceiver.EXTRA_CONSECUTIVE, consecutive)
                putExtra(FailureAlertReceiver.EXTRA_NOTIFICATION_ID, notificationId)
            }
            return PendingIntent.getBroadcast(
                context, "$action:$authorName".hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        val text = if (lastError.length > 120) lastError.take(120) + "…" else lastError
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("作者 $authorName 已连续失败 $threshold 次")
            .setContentText(text)
            .setContentIntent(pending)
            .addAction(0, "查看运行记录", pending)
            .addAction(0, "知道了", actionPending(FailureAlertReceiver.ACTION_ACKNOWLEDGE))
            .addAction(0, "稍后提醒", actionPending(FailureAlertReceiver.ACTION_SNOOZE))
            .setAutoCancel(true)
            .build()
        nm.notify(notificationId, notification)
    }

    /**
     * v1.9.0: weekly failure digest — one notification per week
     * summarising the authors still failing (posted by
     * FailureDigestWorker only when there is something to report).
     * Opens the run log; the full text rides in BigTextStyle.
     */
    fun notifyFailureDigest(context: Context, digestText: String) {
        if (!AuthorRecheck.canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channelId = "weekly_failure_digest"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, "每周失败摘要", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "每周汇总一次仍在失败的作者" },
            )
        }
        val logIntent = Intent(context, ScheduledBatchLogActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, 0, logIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val firstLine = digestText.lines().firstOrNull() ?: "本周失败摘要"
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(firstLine)
            .setContentText(digestText.lines().getOrNull(1) ?: "")
            .setStyle(NotificationCompat.BigTextStyle().bigText(digestText))
            .setContentIntent(pending)
            .addAction(0, "查看运行记录", pending)
            .setAutoCancel(true)
            .build()
        nm.notify(3001, notification)
    }
}

object ScheduledBatchScheduler {

    private const val UNIQUE_NAME = "scheduled-batch"
    private const val UNIQUE_NOW_NAME = "scheduled-batch-now"
    /** v1.9.0: the weekly failure digest's unique work name. */
    private const val UNIQUE_DIGEST_NAME = "failure-digest-weekly"

    /** The constraints the (daily or one-shot) run needs right now. */
    fun constraints(context: Context): Constraints {
        val requireCharging = AppSettings.isScheduledBatchRequireCharging(context)
        // v1.5.0: "仅 Wi-Fi 且充电时" forces UNMETERED + charging.
        // Otherwise the v1.4.0 rule: UNMETERED by default, CONNECTED
        // only when the user allowed any network.
        val network = if (requireCharging || AppSettings.isScheduledBatchRequireUnmetered(context)) {
            NetworkType.UNMETERED
        } else {
            NetworkType.CONNECTED
        }
        return Constraints.Builder()
            .setRequiredNetworkType(network)
            .setRequiresCharging(requireCharging)
            .build()
    }

    /**
     * v1.11.0: the daily schedule as a pure decision, so the JVM test
     * can prove the policy. The v1.10.0 fix (REPLACE, not UPDATE)
     * lived inside schedule(), which calls WorkManager directly —
     * unobservable on the JVM. The enqueue call itself still can't
     * be observed in a unit test (WorkManager needs Android); this
     * proves the decision that is passed to it: the unique name, the
     * REPLACE policy, and the initial delay to the chosen time.
     */
    internal data class PeriodicSchedule(
        val uniqueName: String,
        val policy: ExistingPeriodicWorkPolicy,
        val request: androidx.work.PeriodicWorkRequest,
        val initialDelayMillis: Long,
    )

    internal fun buildSchedule(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        constraints: Constraints,
    ): PeriodicSchedule {
        val delay = ScheduledBatch.initialDelayMillis(nowMillis, hour, minute)
        val request = PeriodicWorkRequestBuilder<ScheduledBatchWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .addTag("scheduled-batch")
            .build()
        // v1.10.0 hardening: REPLACE, not UPDATE. UPDATE keeps the
        // existing periodic work's schedule anchor — a new
        // initialDelay is ignored for existing work — so changing
        // the batch time in settings silently kept the OLD time.
        // Every schedule() call here is an explicit user action
        // (toggle on / time picked / constraint switch), never an
        // app-start re-enqueue, so re-anchoring to the newly chosen
        // time is exactly what the user asked for.
        return PeriodicSchedule(UNIQUE_NAME, ExistingPeriodicWorkPolicy.REPLACE, request, delay)
    }

    /** (Re)schedule the daily run at the user's chosen time. */
    fun schedule(context: Context) {
        if (!AppSettings.isScheduledBatchEnabled(context)) {
            cancel(context)
            return
        }
        val s = buildSchedule(
            AppSettings.getScheduledBatchHour(context),
            AppSettings.getScheduledBatchMinute(context),
            System.currentTimeMillis(),
            constraints(context),
        )
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            s.uniqueName,
            s.policy,
            s.request,
        )
        // v1.9.0: the weekly failure digest rides with the batch —
        // it only runs while the batch is enabled (failures can only
        // accrue from batch runs), and stays silent when nobody is
        // failing.
        scheduleDigest(context)
    }

    /**
     * v1.9.0: (re)schedule the weekly failure digest (every 7 days,
     * FailureDigestWorker). Only notifies when at least one author
     * is still failing.
     */
    fun scheduleDigest(context: Context) {
        val request = PeriodicWorkRequestBuilder<FailureDigestWorker>(7, TimeUnit.DAYS)
            .addTag("failure-digest")
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_DIGEST_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancelDigest(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_DIGEST_NAME)
    }

    /**
     * v1.5.0: run the scheduled batch NOW — the same worker, one-shot.
     * Reuses the same run logic (and the same constraints); the worker
     * knows it is manual from the input data, so it runs even when the
     * daily schedule is switched off, and the run log says 手动.
     */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<ScheduledBatchWorker>()
            .setConstraints(constraints(context))
            .setInputData(workDataOf("manual" to true))
            .addTag("scheduled-batch")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            UNIQUE_NOW_NAME,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        // v1.9.0: the digest rides with the batch — disabling the
        // batch cancels the digest too.
        cancelDigest(context)
    }

    /**
     * v1.6.0: run ONLY the failed authors/apps of one earlier run
     * (its startedMillis is the run id) — the worker's retry mode
     * re-checks just those authors and re-enqueues just those apps;
     * successes are never re-run.
     */
    fun runRetryOnly(context: Context, runId: Long) {
        val request = OneTimeWorkRequestBuilder<ScheduledBatchWorker>()
            .setConstraints(constraints(context))
            .setInputData(workDataOf("manual" to true, "retry_run_id" to runId))
            .addTag("scheduled-batch")
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "$UNIQUE_NOW_NAME-retry-$runId",
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }
}
