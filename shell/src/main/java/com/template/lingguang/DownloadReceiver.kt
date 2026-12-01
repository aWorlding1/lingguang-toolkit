package com.template.lingguang

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/**
 * Download-complete receiver (v1.12.0, source-built).
 *
 * Mirrors the old binary template's `mt.webapp.document` receiver:
 * on `DOWNLOAD_COMPLETE`, resolve the download id to its URI + MIME
 * type via `DownloadManager` and open the file with `ACTION_VIEW`;
 * if nothing can open it, toast. `DOWNLOAD_NOTIFICATION_CLICKED`
 * is registered (as in the old manifest) and needs no handling — the
 * tap opens the system Downloads UI by itself.
 */
class DownloadReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
        if (id < 0) return
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val uri: Uri = dm.getUriForDownloadedFile(id) ?: run {
            Toast.makeText(context, "下载失败", Toast.LENGTH_SHORT).show()
            return
        }
        val mime = dm.getMimeTypeForDownloadedFile(id)
        val open = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime ?: "*/*")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (open.resolveActivity(context.packageManager) != null) {
            context.startActivity(open)
        } else {
            Toast.makeText(context, "下载完成", Toast.LENGTH_SHORT).show()
        }
    }
}
