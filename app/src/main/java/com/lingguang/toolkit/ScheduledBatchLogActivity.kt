package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.lingguang.toolkit.UiKit.simpleScreen
import java.io.File

/**
 * Scheduled-batch run log viewer (v1.5.0, Pro mode): the last 20 runs,
 * newest first, each with its one-line summary (checked / new /
 * packaged / failed / duration). Tapping a run shows the full detail
 * (which authors were checked, which apps were new/packaged/failed and
 * why) and offers to share it as text.
 */
class ScheduledBatchLogActivity : AppCompatActivity() {

    companion object {
        /** v1.6.0: open directly on one run's detail (notification action). */
        const val EXTRA_RUN_ID = "run_id"
    }

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = simpleScreen("定时批量运行记录")
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list)
        setContentView(UiKit.scroll(this, col))
        refresh()
        // v1.6.0: the summary notification opens this run's detail directly.
        val runId = intent.getLongExtra(EXTRA_RUN_ID, -1L)
        if (runId > 0 && ScheduledBatchLogStore.list(this).any { it.startedMillis == runId }) {
            showDetail(runId)
        }
    }

    override fun onResume() {
        super.onResume()
        if (::list.isInitialized) refresh()
    }

    private fun refresh() {
        list.removeAllViews()
        // v1.7.0: per-author failure dashboard — consecutive failures
        // + last error (with cause) + last time, from the history the
        // worker updates after every run (core AuthorFailureHistory).
        val failureText = com.lingguang.toolkit.core.jobs.AuthorFailureHistory
            .formatText(AuthorFailureHistoryStore.load(this))
        list.addView(TextView(this).apply {
            text = failureText.trim()
            textSize = 13f
            setPadding(0, 4, 0, 12)
        })
        val runs = ScheduledBatchLogStore.list(this)
        if (runs.isEmpty()) {
            list.addView(TextView(this).apply { text = "（还没有运行过定时批量）" })
            return
        }
        for (record in runs) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, 12, 0, 12)
            }
            row.addView(TextView(this).apply {
                text = record.summaryLine()
                textSize = 14f
            })
            val btns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            fun small(text: String, onClick: () -> Unit) = android.widget.Button(this).apply {
                this.text = text
                setOnClickListener { onClick() }
            }
            btns.addView(small("查看详情") { showDetail(record.startedMillis) })
            btns.addView(small("分享") { shareRun(record.startedMillis) })
            // v1.7.0: export this run's log file to the user's Drive
            // backup folder (reuses DriveSync's upload path); when
            // Drive is not set up, it says so and offers share-as-text.
            btns.addView(small("导出到 Drive") { exportRunToDrive(record.startedMillis) })
            row.addView(btns)
            list.addView(row)
        }
    }

    /** v1.7.0: upload one run's log text to the Drive backup folder. */
    private fun exportRunToDrive(startedMillis: Long) {
        val text = ScheduledBatchLogStore.formattedText(this, startedMillis)
        if (text.isBlank()) {
            android.widget.Toast.makeText(this, "这条运行记录是空的", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        android.widget.Toast.makeText(this, "正在上传到 Drive…", android.widget.Toast.LENGTH_SHORT).show()
        Thread {
            val fileName = "scheduled-batch-$startedMillis.txt"
            val result = DriveSync.uploadLogFile(
                this, fileName, text.toByteArray(Charsets.UTF_8),
            )
            runOnUiThread {
                if (result.ok) {
                    android.widget.Toast.makeText(this, result.message, android.widget.Toast.LENGTH_LONG).show()
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("导出到 Drive 失败")
                        .setMessage("${result.message}\n\n要改用分享文本吗？")
                        .setPositiveButton("分享文本") { _, _ -> shareRun(startedMillis) }
                        .setNegativeButton("取消", null)
                        .show()
                }
            }
        }.start()
    }

    private fun showDetail(startedMillis: Long) {
        val text = ScheduledBatchLogStore.formattedText(this, startedMillis)
        val record = ScheduledBatchLogStore.list(this).firstOrNull { it.startedMillis == startedMillis }
        val retryJobs = record?.let { com.lingguang.toolkit.core.jobs.BatchRetry.retryJobs(it) } ?: emptyList()
        val builder = AlertDialog.Builder(this)
            .setTitle("运行详情")
            .setMessage(text.ifBlank { "（没有这条记录）" })
            .setPositiveButton("分享") { _, _ -> shareRun(startedMillis) }
            .setNegativeButton("关闭", null)
        // v1.6.0: "仅重试失败的" — re-runs ONLY the failed
        // authors/apps of this run (core BatchRetry.retryJobs);
        // successes are never re-run.
        if (retryJobs.isNotEmpty()) {
            builder.setNeutralButton("仅重试失败的（${retryJobs.size} 项）") { _, _ ->
                ScheduledBatchScheduler.runRetryOnly(this, startedMillis)
                android.widget.Toast.makeText(
                    this,
                    "已开始仅重试失败的：${retryJobs.size} 项（成功的不会重跑）",
                    android.widget.Toast.LENGTH_LONG,
                ).show()
            }
        }
        builder.show()
    }

    private fun shareRun(startedMillis: Long) {
        val text = ScheduledBatchLogStore.formattedText(this, startedMillis)
        if (text.isBlank()) return
        val file = File(cacheDir, "scheduled-batch-$startedMillis.txt")
        file.writeText(text, Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "分享定时批量运行记录"))
    }
}
