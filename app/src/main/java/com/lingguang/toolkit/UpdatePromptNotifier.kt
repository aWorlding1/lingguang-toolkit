package com.lingguang.toolkit

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Proactive update prompts (v1.6.0): when a new bundle lands (after
 * an extract/package job completes — BatchService's job-completion
 * path calls [notifyIfInstalled]) for an app that is already
 * installed on the phone, post a notification "N 个应用可更新" that
 * opens the library's 已安装 tab / 更新全部并安装 flow.
 *
 * Follows the v1.3.0 POST_NOTIFICATIONS pattern: the prompt is
 * ON by default (Pro setting in MainActivity, AppSettings
 * .isUpdatePromptsEnabled); when the notification permission is
 * denied, nothing is posted and the updatable count shows in-app
 * only (the v1.5.0 tab badge already does this).
 */
object UpdatePromptNotifier {

    private const val CHANNEL_ID = "app_updates"
    private const val CHANNEL_NAME = "应用可更新"
    private const val NOTIF_ID = 3001

    /**
     * Check [packageNames] (packages of newly packaged bundles) and
     * notify when at least one is already installed. Returns the
     * number of installed ones (0 = nothing posted).
     */
    fun notifyIfInstalled(context: Context, packageNames: List<String>): Int {
        if (!AppSettings.isUpdatePromptsEnabled(context)) return 0
        if (packageNames.isEmpty()) return 0
        val installed = packageNames.distinct().count { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
        if (installed == 0) return 0
        if (!AuthorRecheck.canPostNotifications(context)) return installed // degrade: tab badge only
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return installed
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "已安装的应用有新 bundle 可更新时提醒" },
            )
        }
        val intent = Intent(context, LibraryActivity::class.java).apply {
            putExtra(LibraryActivity.EXTRA_OPEN_INSTALLED_TAB, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("$installed 个应用可更新")
            .setContentText("点开查看可更新的应用并一键更新安装")
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID, notification)
        return installed
    }
}
