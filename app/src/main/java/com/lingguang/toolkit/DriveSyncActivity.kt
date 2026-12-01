package com.lingguang.toolkit

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.lingguang.toolkit.core.drive.DriveAuth
import com.lingguang.toolkit.core.drive.DriveBackup
import com.lingguang.toolkit.ui.LgBottomSheet
import com.lingguang.toolkit.ui.LingguangTheme
import com.lingguang.toolkit.ui.MainScaffold
import com.lingguang.toolkit.ui.MainTab
import com.lingguang.toolkit.ui.SyncActions
import com.lingguang.toolkit.ui.SyncScreen
import com.lingguang.toolkit.ui.SyncUiState
import java.io.File
import java.util.concurrent.Executors

/**
 * 云同步（Google Drive）设置屏（v1.3.0）。
 *
 * - 备份内容：bundles/ + profiles/ + presets + history + followed
 *   authors + settings，打包成一个带 manifest 的 ZIP（core
 *   DriveBackup），上传到用户自己的 Drive 备份文件夹。
 * - 连接方式：OAuth2 + PKCE，浏览器里登录，令牌存在
 *   EncryptedSharedPreferences。客户端 ID 由用户在 Google Cloud
 *   Console 建（见 docs/drive-sync-setup.md），本应用不硬编码
 *   任何账号、客户端 ID 或文件夹。
 * - 没配好客户端 ID 时同步按钮会明说原因；本地备份/恢复
 *   （同一份 ZIP）始终可用，Drive 只是多一个云端位置。
 * v1.14.0: the screen is now a Compose host (SyncScreen inside
 * MainScaffold); all business logic below is unchanged, only the
 * View widgets are gone — status/progress text that used to live in
 * TextViews is now a toast, and busy state lives in SyncUiState.
 */
class DriveSyncActivity : AppCompatActivity() {

    companion object {
        /** The extras that ride inside every full-set backup ZIP. */
        fun collectExtras(context: Context): Map<String, ByteArray> = mapOf(
            "presets.json" to PresetStore.raw(context).toByteArray(Charsets.UTF_8),
            "authors.json" to FollowedAuthorsStore.raw(context).toByteArray(Charsets.UTF_8),
            "history.json" to HistoryStore.raw(context).toByteArray(Charsets.UTF_8),
            "settings.json" to AppSettings.dumpForBackup(context).toByteArray(Charsets.UTF_8),
        )

        /** Write one extras file back after a restore. */
        fun restoreExtras(context: Context, name: String, bytes: ByteArray) {
            val text = bytes.toString(Charsets.UTF_8)
            when (name) {
                "presets.json" -> PresetStore.restoreRaw(context, text)
                "authors.json" -> FollowedAuthorsStore.restoreRaw(context, text)
                "history.json" -> HistoryStore.restoreRaw(context, text)
                "settings.json" -> AppSettings.restoreFromBackup(context, text)
            }
        }
    }

    private val executor = Executors.newSingleThreadExecutor()
    /** v1.14.0: Compose state — no ViewModel exists; the Activity
     * holds the SyncUiState in mutableStateOf and refreshes it from
     * DriveSync/AppSettings onResume and after each operation.
     * clientIdEdit is the in-progress text of the client-ID field
     * (SyncScreen's onClientIdChange writes it; saving persists it). */
    private var syncState by mutableStateOf(SyncUiState())
    private var clientIdEdit by mutableStateOf("")
    private var showGuide by mutableStateOf(false)
    private var isSyncRunning by mutableStateOf(false)
    /** v1.5.0: cancel flag — still wired into DriveSync.syncNow's
     * isCancelled callback; the Compose screen has no cancel button
     * (wiring-map §10 item 13), so nothing sets this from the UI
     * any more. */
    @Volatile private var syncCancelled: Boolean = false

    private val pickRestoreZip = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        toast("正在恢复本地备份…")
        executor.execute {
            try {
                val staged = File(cacheDir, "local-restore.zip")
                contentResolver.openInputStream(uri)?.use { it.copyTo(staged.outputStream()) }
                    ?: throw IllegalStateException("无法读取备份")
                val report = DriveBackup.restoreBackup(staged, filesDir) { name, bytes ->
                    restoreExtras(this, name, bytes)
                }
                runOnUiThread {
                    toast(
                        "恢复完成：${report.restoredFiles} 个文件，${report.restoredExtras.size} 项设置" +
                            if (report.skipped.isNotEmpty()) "（跳过 ${report.skipped.size} 项）" else "",
                    )
                    refreshStatus()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("恢复失败：${e.message}") }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "云同步与备份"
        clientIdEdit = DriveSync.getClientId(this)
        refreshStatus()
        val actions = SyncActions(
            onClientIdChange = { clientIdEdit = it; refreshStatus() },
            onSaveClientId = {
                DriveSync.setClientId(this, clientIdEdit)
                toast("已保存")
                refreshStatus()
            },
            onShowGuide = { showGuide = true },
            onConnect = {
                if (!DriveSync.isConfigured(this)) {
                    toast("请先填写并保存 OAuth 客户端 ID")
                } else {
                    val url = try {
                        DriveSync.beginAuth(this)
                    } catch (e: Exception) {
                        toast(e.message ?: "无法开始登录")
                        null
                    }
                    if (url != null) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        toast("在浏览器里完成登录，完成后会自动回到本应用")
                    }
                }
            },
            onDisconnect = {
                DriveSync.signOut(this)
                toast("已退出 Google Drive 登录")
                refreshStatus()
            },
            onAutoSync = { checked ->
                DriveSync.setAutoSyncEnabled(this, checked)
                refreshStatus()
            },
            onSyncDelete = { checked ->
                AppSettings.setDriveDeletePropagationEnabled(this, checked)
                toast(if (checked) "已开启同步删除：下次同步前会先列出要删的文件请你确认" else "已关闭同步删除：删除不再同步")
                refreshStatus()
            },
            onSyncNow = { startSyncWithDeleteCheck(null) },
            onRestore = {
                AlertDialog.Builder(this)
                    .setTitle("从 Drive 恢复会覆盖本机的 bundle 和设置")
                    .setMessage("继续吗？建议先做一次本地备份。")
                    .setPositiveButton("恢复") { _, _ ->
                        // v1.5.0: same progress + cancel + delete-check path
                        // as a normal sync (choice = USE_REMOTE).
                        startSyncWithDeleteCheck(DriveSync.ConflictChoice.USE_REMOTE)
                    }
                    .setNegativeButton("取消", null)
                    .show()
            },
            onLocalBackup = { exportLocalBackup() },
            onLocalRestore = { pickRestoreZip.launch("application/zip") },
        )
        setContent {
            LingguangTheme {
                MainScaffold(
                    selected = MainTab.Sync,
                    onSelect = { onTabSelected(it) },
                    title = "云同步与备份",
                ) { inner ->
                    SyncScreen(syncState, actions, Modifier.padding(inner))
                    if (showGuide) {
                        LgBottomSheet(
                            title = "怎么获取客户端 ID",
                            onDismiss = { showGuide = false },
                        ) {
                            Text(setupStepsText())
                        }
                    }
                }
            }
        }
    }

    /** Bottom-tab navigation, mirroring the old
     * UiKit.wireBottomNav behaviour: Home/Library/Installed leave
     * this Activity, Sync stays. (The LibraryActivity intent +
     * EXTRA_OPEN_INSTALLED_TAB here match wireBottomNav exactly.) */
    private fun onTabSelected(tab: MainTab) {
        when (tab) {
            MainTab.Home -> startActivity(
                Intent(this, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                },
            )
            MainTab.Library -> startActivity(Intent(this, LibraryActivity::class.java))
            MainTab.Installed -> startActivity(
                Intent(this, LibraryActivity::class.java).apply {
                    putExtra(LibraryActivity.EXTRA_OPEN_INSTALLED_TAB, true)
                },
            )
            MainTab.Sync -> Unit
        }
    }

    /** Re-check sign-in state when returning to the foreground —
     * the OAuth flow finishes in the browser and comes back via
     * MainActivity.handleIncomingIntent, so isSignedIn can flip
     * while this Activity was in the background. */
    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    /** v1.6.0: show the last 50 sync events (which files changed,
     * when, in which direction, plus merges and deferred conflicts)
     * and offer to share them as text.
     * v1.7.0: tapping one event opens its full file list (which
     * files changed, direction, sizes — SyncHistory already carries
     * the full list; the list screen only showed one-line summaries). */
    private fun showSyncHistory() {
        val events = SyncHistoryStore.list(this)
        if (events.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("同步历史")
                .setMessage("（还没有同步过）")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("同步历史（最近 ${events.size} 次，点一条看完整文件清单）")
            .setItems(events.map { it.summaryLine() }.toTypedArray()) { _, which ->
                showSyncHistoryDetail(events[which])
            }
            .setPositiveButton("分享全部") { _, _ ->
                shareSyncHistory(SyncHistoryStore.formattedAllText(this))
            }
            .setNegativeButton("关闭", null)
            .show()
    }

    /** v1.7.0: one event's full file list (uploads/downloads with
     * sizes, merges, deferred conflicts, skipped deletions). */
    private fun showSyncHistoryDetail(event: com.lingguang.toolkit.core.drive.SyncHistory.Event) {
        val text = com.lingguang.toolkit.core.drive.SyncHistory.formatText(event)
        AlertDialog.Builder(this)
            .setTitle("同步记录 · ${event.summaryLine()}")
            .setMessage(text)
            .setPositiveButton("分享这条") { _, _ -> shareSyncHistory(text) }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun shareSyncHistory(text: String) {
        val file = File(cacheDir, "drive-sync-history.txt")
        file.writeText(text, Charsets.UTF_8)
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "分享同步历史"))
    }

    /**
     * v1.5.0: "立即同步" — when delete propagation is on, compute the
     * delete plan first and ask for confirmation before any deletion
     * runs; otherwise sync straight away. A confirmed plan rides into
     * the sync; a conflict choice (from showConflictDialog) re-enters
     * here with the plan already confirmed.
     */
    private fun startSyncWithDeleteCheck(
        choice: DriveSync.ConflictChoice?,
        perFileDecisions: Map<String, com.lingguang.toolkit.core.drive.PerFileConflict.Side>? = null,
    ) {
        if (!AppSettings.isDriveDeletePropagationEnabled(this)) {
            startSync(choice, null, perFileDecisions)
            return
        }
        setSyncBusy(true)
        executor.execute {
            val plan = runCatching {
                DriveSync.previewDeletePlan(
                    this, filesDir, DriveSyncActivity.collectExtras(this),
                    BuildConfig.VERSION_NAME,
                )
            }.getOrNull()
            runOnUiThread {
                if (plan == null || plan.isEmpty) {
                    if (plan != null && plan.hasConflicts) {
                        showDeleteConflicts(plan)
                    }
                    startSync(choice, null, perFileDecisions)
                } else {
                    setSyncBusy(false)
                    showDeleteConfirmDialog(plan, choice, perFileDecisions)
                }
            }
        }
    }

    /** Files that were modified on one side and deleted on the other:
     * never deleted — just tell the user which ones they are. */
    private fun showDeleteConflicts(plan: com.lingguang.toolkit.core.drive.DeletePropagation.Plan) {
        val lines = plan.conflicts.joinToString("\n") { "· ${it.path}（${it.reason}）" }
        AlertDialog.Builder(this)
            .setTitle("有 ${plan.conflicts.size} 个文件一边改过、一边删了")
            .setMessage("这些文件不会被删除，两边都保留：\n$lines")
            .setPositiveButton("知道了", null)
            .show()
    }

    private fun showDeleteConfirmDialog(
        plan: com.lingguang.toolkit.core.drive.DeletePropagation.Plan,
        choice: DriveSync.ConflictChoice?,
        perFileDecisions: Map<String, com.lingguang.toolkit.core.drive.PerFileConflict.Side>? = null,
    ) {
        // v1.9.0: the confirmation text is the plan's own pure
        // preview (core DeletePropagation.Plan.formatPreviewText) —
        // which files on each side, each with size + mtime, per-side
        // totals, and the grand total — so what confirming would do
        // is shown before anything is deleted. The dialog used to
        // build this text inline (same content, minus the totals).
        AlertDialog.Builder(this)
            .setTitle("同步删除确认")
            .setMessage(plan.formatPreviewText())
            .setPositiveButton("确认删除") { _, _ -> startSync(choice, plan, perFileDecisions) }
            .setNegativeButton("取消") { _, _ ->
                toast("已取消同步（未删除任何文件）")
            }
            .show()
    }

    /** v1.5.0: run the sync with per-file progress + a cancel button. */
    private fun startSync(
        choice: DriveSync.ConflictChoice?,
        deletePlan: com.lingguang.toolkit.core.drive.DeletePropagation.Plan?,
        perFileDecisions: Map<String, com.lingguang.toolkit.core.drive.PerFileConflict.Side>? = null,
    ) {
        syncCancelled = false
        setSyncBusy(true)
        executor.execute {
            val result = runIncrementalSync(choice, deletePlan, perFileDecisions)
            runOnUiThread {
                setSyncBusy(false)
                if (result.conflict != null) showConflictDialog(
                    result.conflict, result.local, result.remote, result.lastSynced,
                )
                else {
                    toast(result.message)
                    refreshStatus()
                }
            }
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    /** v1.4.0: incremental two-way sync (only changed files). */
    private fun runIncrementalSync(
        choice: DriveSync.ConflictChoice?,
        deletePlan: com.lingguang.toolkit.core.drive.DeletePropagation.Plan? = null,
        perFileDecisions: Map<String, com.lingguang.toolkit.core.drive.PerFileConflict.Side>? = null,
    ): DriveSync.IncrementalResult =
        DriveSync.syncNow(
            this, filesDir, collectExtras(this),
            BuildConfig.VERSION_NAME,
            onExtraFile = { name, bytes -> restoreExtras(this, name, bytes) },
            choice = choice,
            // v1.14.0: per-file progress text had no slot in the
            // Compose screen (only the busy spinner), so no progress
            // listener is passed; isCancelled below is still wired.
            isCancelled = { syncCancelled },
            deletePlan = deletePlan,
            perFileDecisions = perFileDecisions,
        )

    /**
     * v1.7.0: both sides changed since the last sync — list the
     * conflicted files INDIVIDUALLY (core PerFileConflict), each with
     * its own [用本地的] / [用 Drive 的] pick, plus [全部用本地的] /
     * [全部用 Drive 的] shortcuts. A file left unpicked stays
     * deferred (it is NOT silently resolved — the next sync still
     * flags it). The old whole-sync buttons are kept below the list
     * for when the user wants one choice for everything.
     *
     * v1.8.0: a preview line above the apply button shows what the
     * current picks would do (upload / download / deferred counts
     * and bytes, merged file count, one line per file). It refreshes
     * on EVERY pick change from the manifests already cached in
     * this dialog — the preview is pure (core
     * PerFileConflict.preview), so flipping a pick never re-runs a
     * diff or a Drive fetch. When any manifest is missing the
     * preview says so and the old behaviour is kept.
     */
    private fun showConflictDialog(
        conflict: com.lingguang.toolkit.core.drive.SyncManifest.ConflictInfo,
        local: com.lingguang.toolkit.core.drive.SyncManifest.Manifest?,
        remote: com.lingguang.toolkit.core.drive.SyncManifest.Manifest?,
        lastSynced: com.lingguang.toolkit.core.drive.SyncManifest.Manifest?,
    ) {
        fun fmtTime(millis: Long): String = if (millis == 0L) "无" else
            java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                .format(java.util.Date(millis))
        fun fmtSize(bytes: Long): String =
            com.lingguang.toolkit.core.library.BundleLibrary.formatSize(bytes)
        val decisions = HashMap<String, com.lingguang.toolkit.core.drive.PerFileConflict.Side>()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 24, 32, 24)
        }
        fun text(s: String, size: Float = 13f) = TextView(this).apply {
            text = s
            textSize = size
            setPadding(0, 6, 0, 6)
        }
        fun button(s: String, onClick: () -> Unit) =
            UiKit.tonalButton(this, s, onClick)
        col.addView(text(
            "本地和 Drive 自上次同步后都变了（本地 ${conflict.localFiles} 个文件，" +
            "Drive ${conflict.remoteFiles} 个文件）。下面是两边都改过的文件，" +
            "逐个选一边；没选的文件会留在下次同步继续问，不会悄悄定下来。",
        ))
        // v1.8.0 preview: what the current picks would do. Refreshed
        // on every pick change (and on initial show) from the cached
        // manifests — pure, no diff, no Drive fetch.
        val tvPreview = text("", 13f)
        fun refreshPreview() {
            if (local == null || remote == null || lastSynced == null) {
                tvPreview.text = "预览不可用（缺少同步数据）"
                return
            }
            val preview = com.lingguang.toolkit.core.drive.PerFileConflict
                .preview(local, remote, lastSynced, decisions)
            tvPreview.text = buildString {
                append("应用后：上传 ${preview.uploadCount} 个文件（${fmtSize(preview.uploadBytes)}），" +
                    "下载 ${preview.downloadCount} 个文件（${fmtSize(preview.downloadBytes)}），" +
                    "待定 ${preview.deferred.size} 个；合并后共 ${preview.mergedFileCount} 个文件")
                if (preview.driveNew.isNotEmpty()) {
                    append("；Drive 上新文件 ${preview.driveNew.size} 个（${fmtSize(preview.driveNewBytes)}）")
                }
                // v1.9.0: every line carries the file's size AND both
                // mtimes (was: size only).
                for (line in preview.uploadLines) append("\n${line.lineText("↑")}")
                for (line in preview.downloadLines) append("\n${line.lineText("↓")}")
                for (line in preview.deferredLines) append("\n${line.lineText("？")}")
            }
        }
        // One row per conflicted file: path + both sides' size/mtime
        // + its own two picks. The pick buttons relabel themselves
        // ("✓ 用本地的") so the current choice is visible.
        val rowButtons = ArrayList<Pair<Button, Button>>()
        for (file in conflict.conflictedFiles) {
            col.addView(text("· ${file.path}", 13f))
            col.addView(text(
                "本地：${fmtSize(file.localSize)} · ${fmtTime(file.localMtimeMillis)}\n" +
                "Drive：${fmtSize(file.remoteSize)} · ${fmtTime(file.remoteMtimeMillis)}" +
                if (file.sameMtime) "\n（两边时间相同、内容不同，系统分不出新旧，必须你选一边）" else "",
                12f,
            ))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            lateinit var btnLocal: Button
            lateinit var btnRemote: Button
            fun refreshRow() {
                val picked = decisions[file.path]
                btnLocal.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL) "✓ 用本地的" else "用本地的"
                btnRemote.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE) "✓ 用 Drive 的" else "用 Drive 的"
            }
            btnLocal = button("用本地的") {
                decisions[file.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL
                refreshRow()
                refreshPreview()
            }
            btnRemote = button("用 Drive 的") {
                decisions[file.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE
                refreshRow()
                refreshPreview()
            }
            row.addView(btnLocal)
            row.addView(btnRemote)
            rowButtons.add(btnLocal to btnRemote)
            col.addView(row)
        }
        if (conflict.conflictedFiles.isEmpty()) {
            col.addView(text("（没有逐个文件可列——整批选一边即可。）"))
        }
        // v1.9.0: Drive 上新文件 — files that exist only on Drive
        // (no local copy). The merge downloads them by default; each
        // row offers [用 Drive 的] (download, the default, recorded
        // explicitly) / [这次跳过] (defer: not downloaded this sync,
        // still flagged as new next time). The bulk button below sets
        // REMOTE for exactly these files and leaves every conflicted
        // file's pick untouched (core PerFileConflict.bulkDriveNew).
        val driveNewContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        col.addView(driveNewContainer)
        fun refreshDriveNew() {
            driveNewContainer.removeAllViews()
            if (local == null || remote == null || lastSynced == null) return
            val preview = com.lingguang.toolkit.core.drive.PerFileConflict
                .preview(local, remote, lastSynced, decisions)
            if (preview.driveNew.isEmpty()) return
            driveNewContainer.addView(text(
                "Drive 上新文件（${preview.driveNew.size} 个，共 ${fmtSize(preview.driveNewBytes)}）：" +
                "默认都会下载；这次不想下的可以逐个跳过。",
                13f,
            ))
            for (e in preview.driveNew) {
                driveNewContainer.addView(text("· ${e.path}", 13f))
                driveNewContainer.addView(text(
                    "Drive：${fmtSize(e.size)} · ${com.lingguang.toolkit.core.drive.PerFileConflict.formatTime(e.mtimeMillis)}（本机没有这个文件）",
                    12f,
                ))
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                lateinit var btnDrive: Button
                lateinit var btnSkip: Button
                fun refreshRow() {
                    val picked = decisions[e.path]
                    btnDrive.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE) "✓ 用 Drive 的" else "用 Drive 的"
                    btnSkip.text = if (picked == com.lingguang.toolkit.core.drive.PerFileConflict.Side.UNDECIDED) "✓ 这次跳过" else "这次跳过"
                }
                btnDrive = button("用 Drive 的") {
                    decisions[e.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE
                    refreshRow()
                    refreshPreview()
                }
                btnSkip = button("这次跳过") {
                    decisions[e.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.UNDECIDED
                    refreshRow()
                    refreshPreview()
                }
                row.addView(btnDrive)
                row.addView(btnSkip)
                refreshRow()
                driveNewContainer.addView(row)
            }
        }
        val shortcuts = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        shortcuts.addView(button("全部用本地的") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.LOCAL
            for ((b, _) in rowButtons) b.text = "✓ 用本地的"
            for ((_, b) in rowButtons) b.text = "用 Drive 的"
            refreshPreview()
        })
        shortcuts.addView(button("全部用 Drive 的") {
            for (f in conflict.conflictedFiles) decisions[f.path] = com.lingguang.toolkit.core.drive.PerFileConflict.Side.REMOTE
            for ((b, _) in rowButtons) b.text = "用本地的"
            for ((_, b) in rowButtons) b.text = "✓ 用 Drive 的"
            refreshPreview()
        })
        col.addView(shortcuts)
        // v1.9.0: "新文件全部用 Drive 的" — the bulk rule for
        // Drive-new files only (conflicted picks untouched).
        val bulkDriveNewRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bulkDriveNewRow.addView(button("新文件全部用 Drive 的") {
            if (local == null || remote == null || lastSynced == null) return@button
            val newFiles = com.lingguang.toolkit.core.drive.PerFileConflict
                .newOnDriveFiles(local, remote)
            val updated = com.lingguang.toolkit.core.drive.PerFileConflict
                .bulkDriveNew(newFiles, decisions)
            decisions.clear()
            decisions.putAll(updated)
            refreshDriveNew()
            refreshPreview()
        })
        col.addView(bulkDriveNewRow)
        col.addView(tvPreview)
        refreshDriveNew()
        refreshPreview()
        val applyBtn = button("应用选择（没选的文件下次再问）") { }
        val dialog = AlertDialog.Builder(this)
            .setTitle("同步冲突：逐个文件选一边（${conflict.conflictedFiles.size} 个）")
            .setView(ScrollView(this).apply { addView(col) })
            .setNegativeButton("取消", null)
            .create()
        applyBtn.setOnClickListener {
            dialog.dismiss()
            startSyncWithDeleteCheck(null, decisions)
        }
        col.addView(applyBtn)
        col.addView(text("整批处理（不逐个选）：", 13f))
        val whole = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        whole.addView(button("整批用 Drive 的") {
            dialog.dismiss()
            applyConflictChoice(DriveSync.ConflictChoice.USE_REMOTE)
        })
        whole.addView(button("整批用本地的") {
            dialog.dismiss()
            applyConflictChoice(DriveSync.ConflictChoice.USE_LOCAL)
        })
        col.addView(whole)
        col.addView(button("整批合并：保留两边的新文件") {
            dialog.dismiss()
            applyConflictChoice(DriveSync.ConflictChoice.MERGE)
        })
        dialog.show()
    }

    private fun applyConflictChoice(choice: DriveSync.ConflictChoice) {
        // v1.5.0: a conflict choice re-enters the delete check, so a
        // confirmed delete plan still rides into this sync.
        startSyncWithDeleteCheck(choice)
    }

    /** v1.14.0: the Compose screen reads busy from SyncUiState —
     * this now just flips isSyncRunning and recomputes state
     * (the old version enabled/disabled the View buttons). */
    private fun setSyncBusy(busy: Boolean) {
        isSyncRunning = busy
        refreshStatus()
    }

    /** Recompute the Compose state from DriveSync/AppSettings.
     * Formatting is the old refreshStatus() logic verbatim: last
     * sync "从未同步"/"刚刚"/"N 分钟前"/"N 小时前"; empty folderId
     * shows the "首次同步时新建「灵光打包备份」" line, otherwise
     * the folderId itself. (The old status card's "客户端 ID：已填/
     * 未填" and last-result lines have no slot in SyncScreen;
     * clientIdSaved carries the former, the latter is dropped.) */
    private fun refreshStatus() {
        val account = DriveSync.getAccountEmail(this).ifBlank { null }
        val last = DriveSync.getLastSyncMillis(this)
        val lastText = if (last == 0L) "从未同步" else {
            val ageMin = (System.currentTimeMillis() - last) / 60000
            if (ageMin < 1) "刚刚" else if (ageMin < 60) "$ageMin 分钟前" else "${ageMin / 60} 小时前"
        }
        val folder = DriveSync.getFolderId(this)
        syncState = SyncUiState(
            connected = DriveSync.isSignedIn(this),
            accountText = account,
            clientId = clientIdEdit,
            clientIdSaved = DriveSync.isConfigured(this),
            lastSyncText = lastText,
            folderText = if (folder.isBlank()) "首次同步时新建「${DriveAuth.BACKUP_FOLDER_NAME}」" else folder,
            autoSync = DriveSync.isAutoSyncEnabled(this),
            syncDelete = AppSettings.isDriveDeletePropagationEnabled(this),
            busy = isSyncRunning,
        )
    }

    private fun exportLocalBackup() {
        toast("正在导出本地备份…")
        executor.execute {
            try {
                val staged = File(cacheDir, "灵光打包_备份.zip")
                DriveBackup.buildBackup(filesDir, collectExtras(this), staged, BuildConfig.VERSION_NAME)
                val published = OutputDirs.publish(this, staged, staged.name)
                runOnUiThread {
                    toast("本地备份已保存：${published.file?.name ?: published.uri}")
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, published.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "分享本地备份"))
                }
            } catch (e: Exception) {
                runOnUiThread { toast("导出失败：${e.message}") }
            }
        }
    }

    /** The OAuth client-ID setup guide, verbatim from the old
     * showSetupSteps() dialog — now shown in the LgBottomSheet
     * opened by SyncScreen's "怎么获取客户端 ID？" button. */
    private fun setupStepsText(): String =
        "1. 打开 console.cloud.google.com，建一个项目。\n" +
            "2. 左侧「API 和服务」→「库」，搜 Google Drive API，点启用。\n" +
            "3. 「OAuth 同意屏幕」→ 用户类型选「外部」→ 填应用名 → 把你的 Google 账号加为测试用户。\n" +
            "4. 「凭据」→「创建凭据」→「OAuth 客户端 ID」→ 应用类型选 Android。\n" +
            "5. 包名填 com.lingguang.toolkit；SHA-1 填本应用签名证书的 SHA-1（调试版用 debug keystore，正式版用发布 keystore；keytool -list -v -keystore <keystore> 可查）。\n" +
            "6. 把生成的客户端 ID（xxx.apps.googleusercontent.com）粘贴到上面保存。\n" +
            "7. 点「连接 Google 账号」，浏览器里登录并允许。\n\n" +
            "注意：未验证的应用首次登录会提示「Google 尚未验证此应用」→ 点「高级」→「前往」。这是你自己的应用，正常。\n" +
            "本应用只申请 drive.file 权限：只能看到它自己创建的备份文件，看不到你 Drive 里别的文件。"

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
