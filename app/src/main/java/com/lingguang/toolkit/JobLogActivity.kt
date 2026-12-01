package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import com.lingguang.toolkit.UiKit.simpleScreen
import java.io.File

/** Per-job log viewer (v1.2.0, Pro mode): full timestamped job log + share/export. */
class JobLogActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_JOB_ID = "job_id"
        const val EXTRA_TITLE = "title"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val jobId = intent.getStringExtra(EXTRA_JOB_ID) ?: run { finish(); return }
        val title = intent.getStringExtra(EXTRA_TITLE) ?: jobId
        val col = simpleScreen("任务日志：$title")
        val logView = TextView(this).apply {
            text = JobLogStore.read(this@JobLogActivity, jobId).ifBlank { "（暂无日志）" }
            textSize = 12f
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(0, 16, 0, 0)
        }
        col.addView(logView)
        col.addView(UiKit.button(this, "分享日志") {
            val file = JobLogStore.file(this, jobId)
            if (!file.isFile) return@button
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "分享任务日志"))
        })
        col.addView(UiKit.button(this, "删除日志") {
            JobLogStore.delete(this, jobId)
            finish()
        })
    }
}
