package com.lingguang.toolkit

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.Recheck
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Followed-author auto re-check (v1.3.0, Pro mode): WorkManager
 * periodic work that re-fetches each followed author's profile and
 * posts a notification when a NEW app appears (contentId compare
 * against the last snapshot — core Recheck).
 *
 * Why WorkManager (and not the BatchService foreground service):
 * re-checks are deferred, system-scheduled background sync — the
 * exact job WorkManager exists for. The foreground service stays
 * for user-initiated batch jobs the user watches. Periodic work
 * survives reboots and Doze; its minimum interval is 15 minutes,
 * which is why the interval picker bottoms out at 15.
 *
 * Notification permission: on Android 13+ (API 33) the worker's
 * notification needs POST_NOTIFICATIONS. The permission is requested
 * when the user enables auto re-check (MainActivity); without it the
 * worker still updates the snapshot and the new apps show as NEW
 * badges in the app — it just cannot push a notification. That
 * degradation is deliberate and documented in the README.
 */
class AuthorRecheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val token = inputData.getString(KEY_TOKEN) ?: return@withContext Result.failure()
        val author = FollowedAuthorsStore.load(applicationContext)
            .firstOrNull { it.token == token }
            ?: return@withContext Result.failure() // unfollowed since scheduling
        val extractor = Extractor(
            client = Extractor.defaultClient(8),
            progress = {},
        )
        val profile = try {
            extractor.fetchProfile(token)
        } catch (e: Exception) {
            // Network/API failure: let WorkManager retry with backoff.
            // A malformed token is permanent — fail instead of retrying forever.
            return@withContext if (e is IllegalArgumentException) Result.failure() else Result.retry()
        }
        val outcome = Recheck.evaluate(author.knownIds, profile.apps)
        FollowedAuthorsStore.updateKnown(
            applicationContext, token, outcome.mergedKnownIds,
            System.currentTimeMillis(),
        )
        if (outcome.shouldNotify) {
            AuthorRecheck.notifyNewApps(applicationContext, author, outcome.newApps)
        }
        Result.success()
    }

    companion object {
        const val KEY_TOKEN = "token"
    }
}

object AuthorRecheck {

    private const val WORK_PREFIX = "author-recheck-"
    private const val CHANNEL_ID = "author_updates"
    private const val CHANNEL_NAME = "作者更新"

    /** Interval choices offered in Pro settings (minutes; 15 = WorkManager minimum). */
    val INTERVAL_CHOICES_MINUTES = listOf(15, 30, 60, 180, 720, 1440)

    fun intervalLabel(minutes: Int): String = when (minutes) {
        15 -> "每 15 分钟"
        30 -> "每 30 分钟"
        60 -> "每小时"
        180 -> "每 3 小时"
        720 -> "每 12 小时"
        1440 -> "每天"
        else -> "每 $minutes 分钟"
    }

    fun uniqueWorkName(token: String): String = WORK_PREFIX + token.hashCode().toString()

    /** Schedule (or reschedule) the periodic check for one author. */
    fun schedule(context: Context, author: FollowedAuthorsStore.Author) {
        val minutes = author.checkIntervalMinutes.coerceIn(15, 1440)
        val request = PeriodicWorkRequestBuilder<AuthorRecheckWorker>(minutes.toLong(), TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setInputData(workDataOf(AuthorRecheckWorker.KEY_TOKEN to author.token))
            .addTag("author-recheck")
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            uniqueWorkName(author.token),
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun cancel(context: Context, token: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueWorkName(token))
    }

    /** (Re)schedule every followed author — called when the master switch is turned on. */
    fun scheduleAllEnabled(context: Context) {
        if (!AppSettings.isAutoRecheckEnabled(context)) return
        for (author in FollowedAuthorsStore.load(context)) {
            schedule(context, author)
        }
    }

    fun cancelAll(context: Context) {
        WorkManager.getInstance(context).cancelAllWorkByTag("author-recheck")
    }

    /** True when the app may post a notification (below API 33 always true). */
    fun canPostNotifications(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

    internal fun notifyNewApps(
        context: Context,
        author: FollowedAuthorsStore.Author,
        newApps: List<com.lingguang.toolkit.core.extract.ProfileApp>,
    ) {
        if (!canPostNotifications(context)) return // degrade: in-app NEW badges only
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID, CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "关注的作者发布新应用时提醒" },
            )
        }
        val names = newApps.take(3).mapNotNull { it.appName }.joinToString("、")
        val intent = Intent(context, ProfileActivity::class.java).apply {
            putExtra(ProfileActivity.EXTRA_TOKEN, author.token)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, author.token.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = "作者 ${author.nickName ?: author.token} 发布了 ${newApps.size} 个新应用"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(if (names.isNotEmpty()) names else "点开查看")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        nm.notify(author.token.hashCode(), notification)
    }
}
