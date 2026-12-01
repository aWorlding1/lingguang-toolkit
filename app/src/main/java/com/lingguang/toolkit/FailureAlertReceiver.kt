package com.lingguang.toolkit

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Failure-alert notification actions (v1.9.0) — the two buttons on
 * a "连续失败 N 次" alert:
 *
 * - "知道了" (ACTION_ACKNOWLEDGE): dismiss this streak's alert for
 *   good (core FailureAlertAck.acknowledge — the streak never
 *   alerts again, even if the worker recomputes the crossing after
 *   a threshold change). A genuinely NEW streak (success reset the
 *   counter, then failures climbed past the threshold again) still
 *   alerts.
 * - "稍后提醒" (ACTION_SNOOZE): re-alert on the next scheduled run
 *   if the author is still failing (core FailureAlertAck.snooze);
 *   if it recovered, the snooze silently lapses.
 *
 * Either way the notification itself is cancelled — the action is
 * the answer, not a tap-through to the log (the notification's
 * content tap still opens the run log, as before).
 */
class FailureAlertReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_ACKNOWLEDGE = "com.lingguang.toolkit.FAILURE_ALERT_ACK"
        const val ACTION_SNOOZE = "com.lingguang.toolkit.FAILURE_ALERT_SNOOZE"
        const val EXTRA_AUTHOR = "author"
        const val EXTRA_CONSECUTIVE = "consecutive"
        const val EXTRA_NOTIFICATION_ID = "notification_id"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val author = intent.getStringExtra(EXTRA_AUTHOR) ?: return
        val consecutive = intent.getIntExtra(EXTRA_CONSECUTIVE, 0)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        when (intent.action) {
            ACTION_ACKNOWLEDGE -> FailureAlertStore.acknowledge(context, author, consecutive)
            ACTION_SNOOZE -> FailureAlertStore.snooze(context, author)
            else -> return
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(notificationId)
    }
}
