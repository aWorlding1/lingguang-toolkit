package com.lingguang.toolkit

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.lingguang.toolkit.core.jobs.ScheduledBatch
import com.lingguang.toolkit.ui.AutoCheckActions
import com.lingguang.toolkit.ui.AutoCheckScreen
import com.lingguang.toolkit.ui.AutoCheckState
import com.lingguang.toolkit.ui.LingguangTheme

/**
 * 自动检查 (v1.14.0, new Activity): thin Compose host for Claude's
 * AutoCheckScreen.
 *
 * RESOLVED MAPPING (wiring-map §6.2): the whole screen is wired to
 * the SCHEDULED BATCH (定时批量), not to author auto-check
 * (AuthorRecheck). Claude's copy sounds like author auto-check, but
 * every control on the screen (time of day, Wi-Fi only, run now, run
 * log) is a scheduled-batch control, and the time default "每天
 * 02:00" is the batch's default. Consequences (values keep their
 * last state; no UI entry any more):
 * - the author auto-check master switch
 *   (AppSettings.isAutoRecheckEnabled) loses its UI entry; already
 *   scheduled per-author checks keep running at their intervals;
 * - the charging constraint (default false), retry-failed-first
 *   (default false), failure-alert threshold (default 3) and the
 *   recheck interval (default 60 min) also lose UI entries and keep
 *   their last values/defaults.
 * The notification-permission request on enabling mirrors
 * MainActivity.requestNotificationPermissionIfNeeded() (same
 * POST_NOTIFICATIONS flow on API 33+; denied = in-app only).
 */
class AutoCheckActivity : AppCompatActivity() {

    private var state by mutableStateOf(AutoCheckState())

    /** POST_NOTIFICATIONS result (v1.3.0 pattern, copied from
     * MainActivity): enabling is already done when this fires — the
     * switch only controls whether new apps can push a
     * notification; without the permission they still show as NEW
     * badges in the app. */
    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) toast("已授予通知权限：作者有新应用时会提醒你")
        else toast("未授予通知权限：新应用只在应用内以 NEW 标记显示")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refreshState()
        val actions = AutoCheckActions(
            onEnabled = { checked ->
                AppSettings.setScheduledBatchEnabled(this, checked)
                if (checked) {
                    ScheduledBatchScheduler.schedule(this)
                    requestNotificationPermissionIfNeeded()
                } else {
                    ScheduledBatchScheduler.cancel(this)
                }
                refreshState()
            },
            onPickTime = { showScheduledBatchTimePicker() },
            onWifiOnly = { checked ->
                AppSettings.setScheduledBatchRequireUnmetered(this, checked)
                ScheduledBatchScheduler.schedule(this)
                refreshState()
            },
            onNotifyUpdates = { checked ->
                AppSettings.setUpdatePromptsEnabled(this, checked)
                if (checked) requestNotificationPermissionIfNeeded()
                refreshState()
            },
            onRunNow = {
                ScheduledBatchScheduler.runNow(this)
                toast("定时批量已开始运行（完成后会记一条运行记录）")
                refreshState()
            },
            onShowLog = {
                startActivity(Intent(this, ScheduledBatchLogActivity::class.java))
            },
        )
        setContent {
            LingguangTheme {
                AutoCheckScreen(
                    onBack = { finish() },
                    s = state,
                    a = actions,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    private fun refreshState() {
        val hour = AppSettings.getScheduledBatchHour(this)
        val minute = AppSettings.getScheduledBatchMinute(this)
        state = AutoCheckState(
            enabled = AppSettings.isScheduledBatchEnabled(this),
            timeText = "每天 ${ScheduledBatch.timeLabel(hour, minute)}",
            wifiOnly = AppSettings.isScheduledBatchRequireUnmetered(this),
            notifyUpdates = AppSettings.isUpdatePromptsEnabled(this),
        )
    }

    /** Mirrors MainActivity.showScheduledBatchTimePicker(): pick a
     * time, save it, re-schedule the daily batch at the new time. */
    private fun showScheduledBatchTimePicker() {
        val dialog = TimePickerDialog(
            this,
            { _, hour, minute ->
                AppSettings.setScheduledBatchTime(this, hour, minute)
                ScheduledBatchScheduler.schedule(this)
                refreshState()
                toast("定时批量时间：每天 ${ScheduledBatch.timeLabel(hour, minute)}")
            },
            AppSettings.getScheduledBatchHour(this),
            AppSettings.getScheduledBatchMinute(this),
            true,
        )
        dialog.setTitle("定时批量时间")
        dialog.show()
    }

    /** Mirrors MainActivity.requestNotificationPermissionIfNeeded():
     * API 33+ only; no-op when already granted. */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) return
        requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
