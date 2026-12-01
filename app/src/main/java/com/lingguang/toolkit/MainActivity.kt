package com.lingguang.toolkit

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.EditText
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.IntegrityCheck
import com.lingguang.toolkit.core.apk.Signing
import com.lingguang.toolkit.core.compat.DeviceCompat
import com.lingguang.toolkit.core.extract.BatchLinks
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.LinkCleaner
import com.lingguang.toolkit.core.extract.MetaJson
import com.lingguang.toolkit.core.extract.PackageNaming
import com.lingguang.toolkit.core.extract.ShareMeta
import com.lingguang.toolkit.core.extract.ZipExport
import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.jobs.PackageNameValidator
import com.lingguang.toolkit.core.jobs.PackagingPreset
import com.lingguang.toolkit.core.library.BundleLibrary
import com.lingguang.toolkit.ui.HomeActions
import com.lingguang.toolkit.ui.HomeScreen
import com.lingguang.toolkit.ui.HomeUiState
import com.lingguang.toolkit.ui.LingguangTheme
import com.lingguang.toolkit.ui.MainScaffold
import com.lingguang.toolkit.ui.MainTab
import com.lingguang.toolkit.ui.Mode
import com.lingguang.toolkit.ui.Orientation
import com.lingguang.toolkit.ui.OverflowMenu
import com.lingguang.toolkit.ui.TaskStatus
import com.lingguang.toolkit.ui.TaskUi
import java.io.File
import java.util.concurrent.Executors

/**
 * 灵光打包 v1.2.0 — dual mode.
 *
 * 简便模式 (Simple, DEFAULT): one screen — paste box + one big
 * 提取并打包 button + progress + result (install/share). No presets,
 * no targetSdk, no concurrency, no queue, no logs visible. Defaults
 * underneath: targetSdk 28, portrait, cover icon, Downloads/灵光打包.
 * A casual user goes paste → installed APK touching zero settings.
 *
 * 专业模式 (Pro): batch queue (pause/resume/retry, foreground
 * service), packaging presets, targetSdk 28/34/35/36 picker,
 * orientation, custom icon, download concurrency, output folder,
 * all-files access, full profile screen, bundle library, per-job logs,
 * batch summaries, duplicate detection, on-device verification.
 *
 * The mode switch is one tap in the top bar, persisted in
 * SharedPreferences; switching never loses jobs or history (the queue
 * is the BatchService singleton, history is persistent). First launch
 * opens in Simple mode with the 3–4 screen tutorial.
 *
 * No emulator was available when this was written, so install / run on
 * a real phone is NOT verified — see README.md. (Extraction was proven
 * on a real phone by the user on 2026-11-29: 墨痕武道 v2, 29 files.)
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_OPEN_BUNDLE = "open_bundle"
    }

    private val executor = Executors.newSingleThreadExecutor()

    // v1.14.0: the Home tab is Compose (ui/HomeScreen.kt). There is no
    // ViewModel in this app, so the Activity holds the Home state in a
    // mutableStateOf and refreshes it from the real sources (see
    // refreshHomeState / refreshHomeQueue). `link` and `busy` are
    // preserved across refreshes (copy keeps them).
    private var homeState by mutableStateOf(HomeUiState())
    /** Foreground single-thread work only (doForegroundExtract /
     * doForegroundPackage) — the background queue's RUNNING state is
     * NOT folded into `busy` (the old setBusy never disabled the
     * home buttons for queue work either). */
    private var isForegroundBusy = false

    private var currentBundleDir: File? = null
    private var currentMeta: ShareMeta? = null
    private var currentApkFile: File? = null
    private var currentApkUri: Uri? = null
    private var currentZipFile: File? = null
    private var currentZipUri: Uri? = null

    private var effectivePreset: PackagingPreset = PackagingPreset.DEFAULTS.first()
    private var summaryShownFor: Set<String> = emptySet()
    /** Jobs whose DONE result has already been applied to the result card. */
    private val appliedJobIds = mutableSetOf<String>()
    /** Jobs whose permission failure has already been shown with a
     * settings button (v1.12.0) — one dialog per job, not one per refresh. */
    private val permissionFailureShownFor = mutableSetOf<String>()
    /** v1.12.0: the first-run all-files prompt shows once per app
     * session while the grant is missing (tap [稍后] dismisses it
     * until the next cold launch); the status chip stays visible
     * regardless, so the grant is never missable. */
    private var allFilesPromptDismissedThisSession = false
    /** Guard so a finished job triggers at most one auto-sync at a time. */
    private var autoSyncRunning = false

    /** Import a shared preset JSON file (v1.3.0). */
    private val pickPresetFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        executor.execute {
            try {
                val text = contentResolver.openInputStream(uri)?.bufferedReader()
                    ?.use { it.readText() } ?: throw IllegalStateException("读不到文件")
                val preset = (kotlinx.serialization.json.Json.parseToJsonElement(text)
                    as? kotlinx.serialization.json.JsonObject)
                    ?.let { PackagingPreset.fromJson(it) }
                    ?: throw IllegalStateException("不是有效的预设 JSON")
                PresetStore.addOrReplace(this, preset)
                AppSettings.setPresetName(this, preset.name)
                runOnUiThread {
                    effectivePreset = preset
                    refreshHomeState()
                    toast("已导入预设：${preset.name}")
                }
            } catch (e: Exception) {
                runOnUiThread { toast("导入失败：${e.message}") }
            }
        }
    }

    private val queueListener = {
        runOnUiThread {
            refreshHomeQueue()
            applyFinishedJobResults()
        }
    }

    private val pickCustomIcon = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        AppSettings.setCustomIconUri(this, uri.toString())
        effectivePreset = effectivePreset.copy(iconChoice = "CUSTOM")
        refreshHomeState()
        toast("已选自定义图标：打包时用作启动图标")
    }

    private val pickSafTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        contentResolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        AppSettings.setSafTreeUri(this, uri.toString())
        AppSettings.setOutputChoice(this, AppSettings.OUTPUT_SAF)
        refreshHomeState()
        toast("输出文件夹已设为所选文件夹")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        effectivePreset = PresetStore.active(this)
        refreshHomeState()
        refreshHomeQueue()
        setContent {
            LingguangTheme {
                MainScaffold(
                    selected = MainTab.Home,
                    onSelect = { tab ->
                        when (tab) {
                            MainTab.Home -> { /* already here */ }
                            MainTab.Library -> startActivity(
                                Intent(this@MainActivity, LibraryActivity::class.java),
                            )
                            MainTab.Installed -> startActivity(
                                Intent(this@MainActivity, LibraryActivity::class.java)
                                    .putExtra(LibraryActivity.EXTRA_OPEN_INSTALLED_TAB, true),
                            )
                            MainTab.Sync -> startActivity(
                                Intent(this@MainActivity, DriveSyncActivity::class.java),
                            )
                        }
                    },
                    title = "灵光打包",
                    actions = {
                        OverflowMenu(
                            listOf(
                                "入门教程" to {
                                    startActivity(Intent(this@MainActivity, TutorialActivity::class.java))
                                },
                                "常见问题" to {
                                    startActivity(Intent(this@MainActivity, FaqActivity::class.java))
                                },
                                "兼容性检查" to {
                                    startActivity(Intent(this@MainActivity, CompatibilityActivity::class.java))
                                },
                                // AutoCheckActivity does not exist yet — a
                                // parallel agent is creating it in this
                                // package; referenced by class so the
                                // build picks it up once it lands.
                                "自动检查（关注作者）" to {
                                    startActivity(Intent(this@MainActivity, AutoCheckActivity::class.java))
                                },
                            ),
                        )
                    },
                ) { inner ->
                    HomeScreen(homeState, homeActions(), Modifier.padding(inner))
                }
            }
        }
        BatchService.addListener(queueListener)
        handleIncomingIntent(intent)

        // First launch: open in Simple mode with the tutorial.
        if (!AppSettings.isTutorialSeen(this)) {
            startActivity(Intent(this, TutorialActivity::class.java))
        }
    }

    // ------------------------------------------------------- home state

    /** Build the Home tab callbacks (ui/HomeScreen.kt HomeActions).
     * Rebuilt on every recomposition; each callback is a thin call
     * into the existing business methods below — no logic lives here. */
    private fun homeActions() = HomeActions(
        onModeChange = { mode ->
            setMode(if (mode == Mode.Pro) AppSettings.Mode.PRO else AppSettings.Mode.SIMPLE)
        },
        onLinkChange = { updateLinkText(it) },
        onPaste = { onPasteClicked() },
        onExtractAndPack = { onExtractPackageClicked() },
        onExtractZip = { onExtractClicked() },
        onBatchPaste = { startActivity(Intent(this, BatchActivity::class.java)) },
        onGrantAllFiles = { AllFilesAccess.request(this) },
        onOrientationChange = { orientation ->
            effectivePreset = effectivePreset.copy(
                orientation = if (orientation == Orientation.Landscape) {
                    ApkPackager.Orientation.LANDSCAPE
                } else {
                    ApkPackager.Orientation.PORTRAIT
                },
                name = "自定义",
            )
            refreshHomeState()
        },
        onTargetSdkChange = { targetSdk ->
            effectivePreset = effectivePreset.copy(targetSdk = targetSdk, name = "自定义")
            refreshHomeState()
        },
        onPickIcon = { pickCustomIcon.launch("image/*") },
        onPickOutputDir = { showOutputFolderDialog() },
        onRetryTask = { id ->
            BatchService.queue.retry(id)
            refreshHomeQueue()
        },
        onPauseAll = {
            BatchService.queue.pauseAll()
            refreshHomeQueue()
        },
        onResumeAll = {
            BatchService.queue.resumeAll()
            refreshHomeQueue()
        },
    )

    /** Re-read every Home field from its real source. `link` and
     * `busy` are kept as-is (the link is user input, busy is the
     * foreground-task flag). Called from onCreate/onResume and after
     * any action that changes one of these sources. */
    private fun refreshHomeState() {
        val iconUri = AppSettings.getCustomIconUri(this)
        homeState = homeState.copy(
            mode = if (AppSettings.getMode(this) == AppSettings.Mode.PRO) Mode.Pro else Mode.Simple,
            hasAllFilesAccess = AllFilesAccess.isGranted(this),
            orientation = if (effectivePreset.orientation == ApkPackager.Orientation.LANDSCAPE) {
                Orientation.Landscape
            } else {
                Orientation.Portrait
            },
            targetSdk = effectivePreset.targetSdk,
            // No stored "name" exists — show the picked file's name
            // (same rule the old tvCustomIcon used), null = cover icon.
            customIconName = iconUri?.let { Uri.parse(it).lastPathSegment ?: "已选择" },
            outputDirLabel = outputDirLabel(),
        )
    }

    /** The old refreshOutputFolderText strings without the "输出：" prefix. */
    private fun outputDirLabel(): String = when (AppSettings.getOutputChoice(this)) {
        AppSettings.OUTPUT_DOWNLOADS -> "下载/灵光打包"
        AppSettings.OUTPUT_SAF -> "已选文件夹（SAF）"
        else -> "应用私有目录"
    }

    /** Re-read the queue card: the batch summary (both modes, as
     * before) plus the Home queue list. */
    private fun refreshHomeQueue() {
        val jobs = BatchService.queue.all()
        maybeShowBatchSummary(jobs)
        homeState = homeState.copy(queue = jobs.toTaskUi())
    }

    /** JobRecord -> TaskUi (wiring-map §1.9): PAUSED has no Claude
     * state, so it shows as Waiting with the progress text as its
     * message; CANCELLED jobs are filtered out, not displayed;
     * progress is always null — no numeric source exists. */
    private fun List<JobQueue.JobRecord>.toTaskUi(): List<TaskUi> =
        filter { it.state != JobQueue.State.CANCELLED }
            .map { job ->
                val status = when (job.state) {
                    JobQueue.State.QUEUED -> TaskStatus.Waiting
                    JobQueue.State.RUNNING -> TaskStatus.Running
                    JobQueue.State.PAUSED -> TaskStatus.Waiting
                    JobQueue.State.DONE -> TaskStatus.Done
                    JobQueue.State.FAILED -> TaskStatus.Failed
                    JobQueue.State.CANCELLED -> TaskStatus.Failed // unreachable: filtered above
                }
                val message = when (job.state) {
                    JobQueue.State.RUNNING, JobQueue.State.PAUSED ->
                        job.progress.ifBlank { null }
                    JobQueue.State.DONE -> job.detail.ifBlank { null }
                    JobQueue.State.FAILED -> job.error
                    else -> null
                }
                TaskUi(id = job.id, title = job.spec.label, status = status, progress = null, message = message)
            }

    /** The old etLink TextWatcher auto-clean, applied at the state
     * boundary instead of in a listener: a pasted share message / URL
     * with a query string is rewritten to the clean share URL as soon
     * as it lands. Hand-typed tokens are left alone (no spaces, no
     * query, shorter than the clean URL) so typing is not disturbed. */
    private fun updateLinkText(text: String) {
        homeState = homeState.copy(link = autoCleanLink(text))
    }

    private fun autoCleanLink(text: String): String {
        val clean = LinkCleaner.detect(text) ?: return text
        val looksPasted = text.contains('\n') || text.contains(' ') ||
            text.contains('?') || text.length > clean.cleanUrl.length
        if (!looksPasted || text == clean.cleanUrl) return text
        return clean.cleanUrl
    }

    /** Replaces the old setBusy's home-button half: only the Compose
     * `busy` flag. (The old setBusy also disabled the result-card
     * buttons and drove the progress bar / status line — those Views
     * no longer exist.) */
    private fun setForegroundBusy(busy: Boolean) {
        isForegroundBusy = busy
        homeState = homeState.copy(busy = isForegroundBusy)
    }

    override fun onResume() {
        super.onResume()
        refreshHomeState()
        maybePromptAllFilesAccess()
        refreshHomeQueue()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        BatchService.removeListener(queueListener)
        executor.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- mode

    private fun setMode(mode: AppSettings.Mode) {
        AppSettings.setMode(this, mode)
        homeState = homeState.copy(
            mode = if (mode == AppSettings.Mode.PRO) Mode.Pro else Mode.Simple,
        )
    }

    /**
     * v1.12.0: first-run prompt — on first launch, and on later
     * resumes while the grant is still missing (once per app session;
     * [稍后] dismisses it until the next cold launch). The dialog
     * explains WHY the grant is needed (files must land in the
     * user-chosen folder) and offers the grant flow directly. The
     * system settings page itself cannot be tested on this VM — see
     * README.
     */
    private fun maybePromptAllFilesAccess() {
        // v1.13.0: only prompt when the chosen output actually needs
        // the grant. The v1.12.0 version prompted every PRIVATE-output
        // user too ("选了下载/灵光打包时…" — a condition the prompt
        // itself stated), nagging for a permission their output
        // choice never needs. The status chip still shows the grant
        // state, and the pre-extraction gate prompts the moment the
        // output choice makes the grant necessary.
        if (!AllFilesGate.needsGrant(this)) return
        // First launch: the core predicate. Later resumes while the
        // grant is still missing: the same dialog, once per app
        // session — [稍后] dismisses it until the next cold launch, so
        // it never nags twice in one run, but it can never be missed
        // across launches either. The Home permission banner carries
        // the reminder in between.
        val firstRunPrompt = DeviceCompat.AllFilesAccess.shouldShowFirstRunPrompt(
            granted = false,
            promptShownBefore = AppSettings.isAllFilesPromptShown(this),
        )
        if (!firstRunPrompt && allFilesPromptDismissedThisSession) return
        AppSettings.setAllFilesPromptShown(this)
        AlertDialog.Builder(this)
            .setTitle("先授予“全部文件访问权限”")
            .setMessage(
                "灵光打包要把成品（ZIP 源码 / APK）保存到你选的文件夹。" +
                    "选了“下载/灵光打包”时，没有这项权限就写不进去，提取到一半会失败。\n\n" +
                    "现在就去授予？以后也可以随时点首页的权限状态授予。",
            )
            .setPositiveButton("去授予") { _, _ -> AllFilesAccess.request(this) }
            .setNegativeButton("稍后") { _, _ ->
                allFilesPromptDismissedThisSession = true
            }
            .setOnCancelListener { allFilesPromptDismissedThisSession = true }
            .show()
    }

    /**
     * v1.12.0: the compatibility warning is a status line now, not a
     * blocking dialog — the old dialog cost an extra tap on every
     * extract on devices with a preflight warning (old WebView /
     * Android < 28), and the warning itself never blocked anything.
     * Simple-mode tap count after paste: 1 (the CTA), warning or not.
     */
    private fun showCompatWarningInline(warning: String) {
        // v1.14.0: no status line in the Compose home — the warning is
        // kept in the (in-memory) log only. Still warn, never block.
        log("兼容性提醒：$warning")
    }

    // ---------------------------------------------------------------- incoming intents

    private fun handleIncomingIntent(intent: Intent?) {
        // v1.3.0: Drive OAuth redirect — the browser hands the auth code
        // back via the custom scheme. Handle it BEFORE the generic
        // ACTION_VIEW branch (which would otherwise treat the redirect
        // URI as a Lingguang link).
        val data = intent?.data
        if (data != null && data.scheme == "com.lingguang.toolkit" &&
            data.host == "oauth2redirect") {
            executor.execute {
                val result = DriveSync.handleAuthRedirect(this, data)
                runOnUiThread { toast(result.message) }
            }
            return
        }
        val bundlePath = intent?.getStringExtra(EXTRA_OPEN_BUNDLE)
        if (!bundlePath.isNullOrBlank()) {
            val dir = File(bundlePath)
            val meta = MetaJson.read(dir)
            if (meta != null) selectBundle(meta, dir)
            return
        }
        val text: String? = when (intent?.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            Intent.ACTION_VIEW -> intent.dataString
            else -> null
        }
        if (!text.isNullOrBlank()) {
            // v1.12.0: a shared block with several links goes to the
            // batch screen (checkbox list) instead of taking only the
            // first link.
            val batch = BatchLinks.parse(text)
            if (batch.linkItems.size > 1) {
                val batchIntent = Intent(this, BatchActivity::class.java)
                batchIntent.putExtra(BatchActivity.EXTRA_TEXT, text)
                startActivity(batchIntent)
                return
            }
            val clean = LinkCleaner.detect(text)
            if (clean != null && clean.isProfile) {
                val profileIntent = Intent(this, ProfileActivity::class.java)
                profileIntent.putExtra(ProfileActivity.EXTRA_LINK, clean.cleanUrl)
                startActivity(profileIntent)
            } else if (clean != null) {
                updateLinkText(clean.cleanUrl)
                onExtractPackageClicked()
            } else {
                updateLinkText(text.trim())
            }
        }
    }

    // ---------------------------------------------------------------- clipboard

    // v1.14.0: the clipboard auto-detect chip (checkClipboard /
    // onClipboardChipClicked) is gone — Claude's Home has no chip
    // slot. The paste button (onPasteClicked) is the only entry left.

    private fun onPasteClicked() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val text = runCatching {
            cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        }.getOrNull()
        if (text.isNullOrBlank()) {
            toast(getString(R.string.toast_clipboard_empty))
            return
        }
        // updateLinkText applies the old TextWatcher auto-clean.
        updateLinkText(text)
        LinkCleaner.detect(text)?.let { toast(getString(R.string.toast_identified, it.id)) }
    }

    // ---------------------------------------------------------------- extract (foreground, single)

    private fun onExtractClicked() {
        val raw = homeState.link
        if (raw.isBlank()) {
            toast(getString(R.string.toast_no_link))
            return
        }
        val clean = try {
            LinkCleaner.clean(raw)
        } catch (e: LinkCleaner.NoLinkException) {
            toast(e.message ?: getString(R.string.toast_no_link))
            return
        }
        if (clean.isProfile) {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra(ProfileActivity.EXTRA_LINK, clean.cleanUrl)
            startActivity(intent)
            return
        }
        updateLinkText(clean.cleanUrl)
        checkDuplicateAndRun(clean) { doForegroundExtract(clean.cleanUrl) }
    }

    private fun foregroundExtractor(): Extractor =
        Extractor(
            client = Extractor.defaultClient(AppSettings.getConcurrency(this)),
            progress = { msg -> log(msg) },
        )

    private fun doForegroundExtract(url: String) {
        setForegroundBusy(true)
        executor.execute {
            try {
                val ex = foregroundExtractor()
                val meta = ex.queryShareInfo(url)
                log("应用：${meta.appName}  v${meta.version}  作者：${meta.author}")
                val outDir = bundleDirFor(meta.appName, meta.version)
                val result = ex.extract(meta, outDir, threads = AppSettings.getConcurrency(this))
                log("提取完成：${result.fileCount} 个文件，耗时 ${result.phaseMillis}")
                runOnUiThread {
                    selectBundle(meta, outDir)
                    setForegroundBusy(false)
                }
            } catch (e: Exception) {
                log("提取失败：${e.message}")
                runOnUiThread { setForegroundBusy(false) }
            }
        }
    }

    // ---------------------------------------------------------------- one-tap extract + package

    private fun onExtractPackageClicked() {
        val raw = homeState.link
        if (raw.isBlank()) {
            toast(getString(R.string.toast_no_link))
            return
        }
        val batch = BatchLinks.parse(raw)
        if (batch.items.isEmpty()) {
            toast(getString(R.string.toast_no_link))
            return
        }
        // Profile links go to the author screen, not the batch queue.
        val profileItem = batch.items.firstOrNull { it.link?.isProfile == true }
        if (profileItem != null) {
            val intent = Intent(this, ProfileActivity::class.java)
            intent.putExtra(ProfileActivity.EXTRA_LINK, profileItem.link!!.cleanUrl)
            startActivity(intent)
            return
        }
        // v1.12.0: pre-extraction gate — prompt for the all-files
        // grant FIRST when the chosen output needs it; never start
        // the work and fail halfway. (Extract-only writes to the
        // private bundle dir and is never gated.)
        AllFilesGate.ensure(this) {
            enqueueBatchWithDuplicateCheck(batch)
        }
    }

    private fun enqueueBatchWithDuplicateCheck(batch: BatchLinks.Batch) {
        // Duplicate detection across the batch (by contentId in _meta.json).
        val duplicates = batch.items.mapNotNull { item ->
            val link = item.link ?: return@mapNotNull null
            val existing = MetaJson.findByContentId(File(filesDir, "bundles"), link.id)
            if (existing != null) item to existing else null
        }
        if (duplicates.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("已有 ${duplicates.size} 个应用已提取过")
                .setMessage(duplicates.joinToString("\n") { (item, _) -> item.link?.cleanUrl ?: "" })
                .setPositiveButton("全部重新提取") { _, _ ->
                    enqueueBatch(batch, skipDuplicates = false)
                }
                .setNegativeButton("跳过已有的") { _, _ ->
                    enqueueBatch(batch, skipDuplicates = true)
                }
                .show()
            return
        }
        enqueueBatch(batch, skipDuplicates = false)
    }

    private fun enqueueBatch(batch: BatchLinks.Batch, skipDuplicates: Boolean) {
        // v1.12.0: the pre-flight warning is a status line now, not a
        // blocking dialog (was: +1 tap on every extract on affected
        // devices). Warn, never block — and never cost a tap. The
        // warning stays on the status line next to the queue message
        // instead of being overwritten by it.
        val warning = CompatibilityActivity.preflightWarning(this)
        warning?.let { log("兼容性提醒：$it") }
        var queued = 0
        for (item in batch.items) {
            val link = item.link ?: continue
            if (skipDuplicates) {
                val existing = MetaJson.findByContentId(File(filesDir, "bundles"), link.id)
                if (existing != null) continue
            }
            BatchService.enqueue(
                this,
                JobQueue.JobSpec(
                    label = link.id,
                    kind = JobQueue.Kind.EXTRACT_AND_PACKAGE,
                    input = link.cleanUrl,
                    presetName = effectivePreset.name,
                ),
            )
            queued++
        }
        if (queued > 0) {
            // v1.14.0: no status line in the Compose home — the queue
            // message goes to the log; the toast is the visible signal.
            log("已加入批量队列：$queued 个任务，后台继续执行")
            toast("已加入批量队列：$queued 个")
        } else {
            toast("全部已跳过（素材库里已有）")
        }
        refreshHomeQueue()
    }

    // ---------------------------------------------------------------- duplicates (single)

    /** Single-link duplicate prompt: [重新提取] / [直接打包已有包] / [跳过]. */
    private fun checkDuplicateAndRun(clean: LinkCleaner.CleanLink, run: () -> Unit) {
        val existing = MetaJson.findByContentId(File(filesDir, "bundles"), clean.id)
        if (existing == null) {
            run()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("这个应用已经提取过了")
            .setMessage("素材库里已有 ${existing.name}，要怎么做？")
            .setPositiveButton("重新提取") { _, _ -> run() }
            .setNeutralButton("直接打包已有包") { _, _ ->
                BatchService.enqueue(
                    this,
                    JobQueue.JobSpec(
                        label = existing.name,
                        kind = JobQueue.Kind.PACKAGE,
                        input = existing.absolutePath,
                        presetName = effectivePreset.name,
                    ),
                )
                toast("已加入打包队列")
            }
            .setNegativeButton("跳过") { _, _ ->
                val meta = MetaJson.read(existing)
                if (meta != null) selectBundle(meta, existing)
            }
            .show()
    }

    private fun bundleDirFor(appName: String?, version: String?): File {
        val seg = PackageNaming.deriveSegment(appName) ?: "app"
        // Versioned dirs (v1.2.0): re-extracts keep the old bundle.
        return BundleLibrary.versionedBundleDir(File(filesDir, "bundles"), seg, version)
    }

    /** Remember a bundle as the current one (v1.14.0: no result card
     * in the Compose home — the current bundle is only kept as the
     * input for the foreground package / preview / share flows, and
     * recorded in history). */
    private fun selectBundle(meta: ShareMeta, outDir: File) {
        val indexFile = File(outDir, "index.html")
        val files = outDir.walkTopDown().filter { it.isFile }.toList()
        currentBundleDir = outDir
        currentMeta = meta
        currentZipFile = null
        currentZipUri = null
        currentApkFile = null
        currentApkUri = null
        HistoryStore.record(this, meta, outDir)
        log("提取完成：${files.size} 个文件，index.html ${if (indexFile.exists()) "已生成" else "缺失"}")
    }

    // ---------------------------------------------------------------- presets

    private fun showPresetPicker() {
        val userPresets = PresetStore.load(this)
        val gallery = com.lingguang.toolkit.core.jobs.PresetGallery.GALLERY
        // One list: the user's saved presets, then the built-in
        // gallery (★). Applying a gallery preset never writes to the
        // user's saved presets — only the active name is remembered.
        val names = (userPresets.map { it.name } +
            gallery.map { "★ ${it.preset.name}（${it.description}）" }).toTypedArray()
        val checked = userPresets.indexOfFirst { it.name == effectivePreset.name }
            .takeIf { it >= 0 }
            ?: gallery.indexOfFirst { it.preset.name == effectivePreset.name }
                .takeIf { it >= 0 }?.let { it + userPresets.size }
            ?: 0
        AlertDialog.Builder(this)
            .setTitle("选择打包预设")
            .setSingleChoiceItems(names, checked) { dialog, which ->
                if (which < userPresets.size) {
                    effectivePreset = userPresets[which]
                    AppSettings.setPresetName(this, effectivePreset.name)
                } else {
                    applyGalleryPreset(gallery[which - userPresets.size])
                }
                refreshHomeState()
                dialog.dismiss()
            }
            // v1.3.0: preset sharing — export/import as JSON via the share sheet.
            .setPositiveButton("分享当前预设") { _, _ ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "灵光打包预设 ${effectivePreset.name}")
                    putExtra(Intent.EXTRA_TEXT, effectivePreset.toJson().toString())
                }
                startActivity(Intent.createChooser(intent, "分享预设 ${effectivePreset.name}"))
            }
            // v1.5.0: discovery + import live under "更多…" (a dialog
            // has three button slots; the picker already uses all of them).
            .setNeutralButton("更多…") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("预设")
                    .setItems(arrayOf("发现预设…", "从文件导入…", "从链接导入…")) { _, which ->
                        when (which) {
                            0 -> showPresetDiscovery()
                            1 -> pickPresetFile.launch("application/json")
                            2 -> showPresetUrlImport()
                        }
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /**
     * v1.5.0: "发现预设" — the four built-in presets' own JSON export
     * first (bundled, no network), then the preset links the user
     * added (persisted in PresetLinkStore), then "添加预设链接…".
     * v1.6.0: a second discovery source — preset indexes (a pasted
     * URL to an index JSON file, {"presets": [{name, url}]}; invalid
     * entries are listed on screen and skipped, never silently
     * dropped) — plus "添加预设索引…".
     */
    private fun showPresetDiscovery() {
        val bundles = com.lingguang.toolkit.core.jobs.PresetGallery.discoveryBundles()
        val links = PresetLinkStore.load(this)
        val indexes = PresetLinkStore.loadIndexes(this)
        val labels = ArrayList<String>()
        val kinds = ArrayList<Int>() // 0 = bundled JSON, 1 = user link, 2 = add link, 3 = index, 4 = add index
        for (b in bundles) {
            val galleryPreset = com.lingguang.toolkit.core.jobs.PresetGallery.findByName(b.name)
                ?: continue
            labels.add("内置：${b.name}（${com.lingguang.toolkit.core.jobs.PresetGallery.describe(galleryPreset.preset)}）")
            kinds.add(0)
        }
        for (url in links) {
            labels.add("链接：$url")
            kinds.add(1)
        }
        for (url in indexes) {
            labels.add("索引：$url")
            kinds.add(3)
        }
        labels.add("＋ 添加预设链接…")
        kinds.add(2)
        labels.add("＋ 添加预设索引…")
        kinds.add(4)
        AlertDialog.Builder(this)
            .setTitle("发现预设")
            .setItems(labels.toTypedArray()) { dialog, which ->
                when (kinds[which]) {
                    0 -> {
                        val bundle = bundles[which]
                        val preset = com.lingguang.toolkit.core.jobs.PresetGallery
                            .parsePresetFromText(bundle.jsonText)
                        if (preset == null) {
                            toast("内置预设解析失败")
                        } else {
                            showImportedPresetConfirm(preset)
                        }
                    }
                    1 -> {
                        val url = links[which - bundles.size]
                        AlertDialog.Builder(this)
                            .setTitle(url)
                            .setItems(arrayOf("导入这个预设", "删除这个链接")) { _, action ->
                                if (action == 0) fetchPresetFromUrl(url)
                                else {
                                    PresetLinkStore.remove(this, url)
                                    toast("已删除预设链接")
                                }
                            }
                            .setNegativeButton("取消", null)
                            .show()
                    }
                    3 -> {
                        val url = indexes[which - bundles.size - links.size]
                        fetchPresetIndex(url)
                    }
                    4 -> showAddPresetIndexDialog()
                    2 -> showAddPresetLinkDialog()
                }
                dialog.dismiss()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** v1.6.0: fetch a preset-index JSON and list its entries.
     * Invalid entries are shown in the dialog text and skipped —
     * never silently dropped. Tapping a valid entry imports that
     * preset with the same validator as URL import. */
    private fun fetchPresetIndex(indexUrl: String) {
        executor.execute {
            try {
                val client = okhttp3.OkHttpClient.Builder().build()
                val req = okhttp3.Request.Builder().url(indexUrl)
                    .header("User-Agent", "lingguang-toolkit/1.9.0")
                    .build()
                val text = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    resp.body?.string() ?: throw IllegalStateException("空响应")
                }
                val parsed = com.lingguang.toolkit.core.jobs.PresetIndex.parse(text)
                    ?: throw IllegalStateException("不是有效的预设索引 JSON（需要 {\"presets\": [{name, url}]}）")
                runOnUiThread { showPresetIndexEntries(indexUrl, parsed) }
            } catch (e: Exception) {
                runOnUiThread { toast("拉取索引失败：${e.message}") }
            }
        }
    }

    private fun showPresetIndexEntries(
        indexUrl: String,
        parsed: com.lingguang.toolkit.core.jobs.PresetIndex.ParseResult,
    ) {
        if (parsed.valid.isEmpty()) {
            val invalidText = if (parsed.invalid.isEmpty()) "（索引里没有预设）" else
                "无效条目（已跳过）：\n" + parsed.invalid.joinToString("\n") { "· ${it.label}：${it.reason}" }
            AlertDialog.Builder(this)
                .setTitle("预设索引")
                .setMessage(invalidText)
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        val message = buildString {
            append("索引：$indexUrl\n共 ${parsed.valid.size} 个预设")
            if (parsed.invalid.isNotEmpty()) {
                append("\n\n无效条目（已跳过，不会导入）：\n")
                for (bad in parsed.invalid) append("· ${bad.label}：${bad.reason}\n")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("预设索引")
            .setMessage(message)
            .setItems(parsed.valid.map { entry ->
                buildString {
                    append(entry.name)
                    entry.description?.takeIf { it.isNotBlank() }?.let { append(" — $it") }
                    entry.author?.takeIf { it.isNotBlank() }?.let { append("\n作者：$it") }
                    entry.updated?.takeIf { it.isNotBlank() }?.let { append("\n更新：$it") }
                    if (entry.minVersion > 1) append("\n最低版本 v${entry.minVersion}")
                }
            }.toTypedArray()) { _, which ->
                val entry = parsed.valid[which]
                // v1.9.0: minVersion is ENFORCED now (core
                // PresetIndex.enforceMinVersion) — a preset that
                // needs a newer app than the one running is BLOCKED
                // by default; only the explicit [仍要导入] override
                // lets it through, and the override is recorded in
                // the import result (shown in the diff dialog + the
                // success toast). v1.8.0 only warned.
                val enforcement = com.lingguang.toolkit.core.jobs.PresetIndex
                    .enforceMinVersion(entry, BuildConfig.VERSION_CODE)
                if (!enforcement.allowed) {
                    AlertDialog.Builder(this)
                        .setTitle("预设需要更新的应用")
                        .setMessage("${enforcement.message}\n\n默认不导入这个预设——点「仍要导入」才会继续（导入后可能缺少它用到的功能）。")
                        .setPositiveButton("仍要导入") { _, _ ->
                            fetchPresetFromUrl(entry.url, entry, minVersionOverride = true)
                        }
                        .setNegativeButton("取消", null)
                        .show()
                } else {
                    fetchPresetFromUrl(entry.url, entry)
                }
            }
            .setNeutralButton("删除这个索引") { _, _ ->
                PresetLinkStore.removeIndex(this, indexUrl)
                toast("已删除预设索引")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** v1.6.0: paste a preset-index JSON URL. It is fetched and
     * validated before it is stored (an invalid index is rejected
     * with the reason, not saved). */
    private fun showAddPresetIndexDialog() {
        val input = EditText(this).apply {
            hint = "https://…/presets-index.json"
            setText("")
        }
        AlertDialog.Builder(this)
            .setTitle("添加预设索引")
            .setMessage("粘贴一个预设索引 JSON 的链接（内容是 {\"presets\": [{\"name\": \"…\", \"url\": \"https://…preset.json\"}]}；v2 索引的条目还可以带 \"description\"（说明文字）、\"minVersion\"（最低版本，非负整数）、\"author\"（作者）和 \"updated\"（更新时间）——作者和更新时间会显示在索引列表里。索引里的每个预设点一下就能导入，无效条目会列出来跳过。")
            .setView(input)
            .setPositiveButton("添加") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isBlank()) {
                    toast("请先粘贴链接")
                    return@setPositiveButton
                }
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    toast("链接要以 http:// 或 https:// 开头")
                    return@setPositiveButton
                }
                executor.execute {
                    try {
                        val client = okhttp3.OkHttpClient.Builder().build()
                        val req = okhttp3.Request.Builder().url(url)
                            .header("User-Agent", "lingguang-toolkit/1.9.0")
                            .build()
                        val text = client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                            resp.body?.string() ?: throw IllegalStateException("空响应")
                        }
                        val parsed = com.lingguang.toolkit.core.jobs.PresetIndex.parse(text)
                            ?: throw IllegalStateException("不是有效的预设索引 JSON")
                        PresetLinkStore.addIndex(this, url)
                        runOnUiThread {
                            toast("已添加预设索引：${parsed.valid.size} 个预设" +
                                if (parsed.invalid.isNotEmpty()) "（${parsed.invalid.size} 个无效条目将被跳过）" else "")
                        }
                    } catch (e: Exception) {
                        runOnUiThread { toast("添加索引失败：${e.message}") }
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** v1.5.0: paste a preset-JSON URL into the discovery list. */
    private fun showAddPresetLinkDialog() {
        val input = EditText(this).apply {
            hint = "https://…/preset.json"
            setText("")
        }
        AlertDialog.Builder(this)
            .setTitle("添加预设链接")
            .setMessage("粘贴一个预设 JSON 的链接（返回的必须是预设 JSON 对象）。它会保存在「发现预设」列表里，点一下就能导入。")
            .setView(input)
            .setPositiveButton("添加") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isBlank()) {
                    toast("请先粘贴链接")
                    return@setPositiveButton
                }
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    toast("链接要以 http:// 或 https:// 开头")
                    return@setPositiveButton
                }
                PresetLinkStore.add(this, url)
                toast("已添加预设链接")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** v1.5.0: fetch a preset JSON from a URL and show it before applying. */
    /**
     * v1.5.0: fetch a preset JSON from a URL and show it before applying.
     * v1.9.0: [indexEntry] carries the index entry this preset came
     * from (its author/updated show at the top of the diff dialog);
     * [minVersionOverride] records that the user overrode the
     * minVersion block with [仍要导入] (the override is shown in the
     * diff dialog and the success toast — never silent).
     */
    private fun fetchPresetFromUrl(
        url: String,
        indexEntry: com.lingguang.toolkit.core.jobs.PresetIndex.IndexEntry? = null,
        minVersionOverride: Boolean = false,
    ) {
        executor.execute {
            try {
                val client = okhttp3.OkHttpClient.Builder().build()
                val req = okhttp3.Request.Builder().url(url)
                    .header("User-Agent", "lingguang-toolkit/1.9.0")
                    .build()
                val text = client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    resp.body?.string() ?: throw IllegalStateException("空响应")
                }
                val preset = com.lingguang.toolkit.core.jobs.PresetGallery.parsePresetFromText(text)
                    ?: throw IllegalStateException("不是有效的预设 JSON")
                runOnUiThread { showImportedPresetConfirm(preset, indexEntry, minVersionOverride) }
            } catch (e: Exception) {
                runOnUiThread { toast("导入失败：${e.message}") }
            }
        }
    }

    /** v1.4.0: apply a built-in gallery preset (never overwrites user presets). */
    private fun applyGalleryPreset(galleryPreset: com.lingguang.toolkit.core.jobs.PresetGallery.GalleryPreset) {
        effectivePreset = galleryPreset.preset
        AppSettings.setPresetName(this, galleryPreset.preset.name)
        galleryPreset.concurrency?.let { AppSettings.setConcurrency(this, it) }
        refreshHomeState()
        toast("已应用预设：${galleryPreset.preset.name}（${galleryPreset.description}）")
    }

    /** v1.4.0: import a preset from a pasted JSON URL — fetched over
     * OkHttp, validated with the SAME codec as file import
     * (PresetGallery.parsePresetFromText), and shown on screen before
     * applying. */
    private fun showPresetUrlImport() {
        val input = EditText(this).apply {
            hint = "https://…/preset.json"
            setText("")
        }
        AlertDialog.Builder(this)
            .setTitle("从链接导入预设")
            .setMessage("粘贴一个预设 JSON 的链接（返回的必须是预设 JSON 对象）。")
            .setView(input)
            .setPositiveButton("拉取") { _, _ ->
                val url = input.text.toString().trim()
                if (url.isBlank()) {
                    toast("请先粘贴链接")
                    return@setPositiveButton
                }
                executor.execute {
                    try {
                        val client = okhttp3.OkHttpClient.Builder().build()
                        val req = okhttp3.Request.Builder().url(url)
                            .header("User-Agent", "lingguang-toolkit/1.9.0")
                            .build()
                        val text = client.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                            resp.body?.string() ?: throw IllegalStateException("空响应")
                        }
                        val preset = com.lingguang.toolkit.core.jobs.PresetGallery.parsePresetFromText(text)
                            ?: throw IllegalStateException("不是有效的预设 JSON")
                        runOnUiThread { showImportedPresetConfirm(preset) }
                    } catch (e: Exception) {
                        runOnUiThread { toast("导入失败：${e.message}") }
                    }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** Show the fetched preset's settings on screen before applying.
     * v1.6.0: if a same-name preset already exists with a HIGHER
     * version, warn before overwriting ("已有更新的版本 vX，确定用
     * vY 覆盖吗？") and only overwrite on confirm; same-or-newer
     * version imports without the warning.
     * v1.9.0: [indexEntry] / [minVersionOverride] thread through to
     * the diff dialog (author/updated header + the recorded
     * minVersion override). */
    private fun showImportedPresetConfirm(
        preset: PackagingPreset,
        indexEntry: com.lingguang.toolkit.core.jobs.PresetIndex.IndexEntry? = null,
        minVersionOverride: Boolean = false,
    ) {
        val existing = PresetStore.load(this).firstOrNull { it.name == preset.name }
        val warning = com.lingguang.toolkit.core.jobs.PresetGallery
            .importDecision(existing, preset).warning
        if (warning == null) {
            applyImportedPreset(preset, indexEntry, minVersionOverride)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("导入预设：${preset.name}")
            .setMessage(
                "${com.lingguang.toolkit.core.jobs.PresetGallery.describe(preset)}\n\n$warning",
            )
            .setPositiveButton("仍要覆盖") { _, _ -> applyImportedPreset(preset, indexEntry, minVersionOverride) }
            .setNegativeButton("取消", null)
            .show()
    }

    /** v1.7.0: show WHAT CHANGES vs the active preset (core
     * PresetDiff — targetSdk / orientation / concurrency / icon /
     * package prefix, each marked 相同 or "旧值 → 新值") and only
     * apply on confirm.
     * v1.9.0: the dialog also shows the index entry's author +
     * updated at the top (when present), and when the import
     * overrode the minVersion block it says so in the dialog — the
     * override is recorded, never silent. */
    private fun applyImportedPreset(
        preset: PackagingPreset,
        indexEntry: com.lingguang.toolkit.core.jobs.PresetIndex.IndexEntry? = null,
        minVersionOverride: Boolean = false,
    ) {
        val diff = com.lingguang.toolkit.core.jobs.PresetDiff.diff(
            effectivePreset, preset, AppSettings.getConcurrency(this),
        )
        val message = com.lingguang.toolkit.core.jobs.PresetGallery.describe(preset) +
            "\n\n" + com.lingguang.toolkit.core.jobs.PresetDiff.formatText(
                effectivePreset.name, preset, diff,
                incomingAuthor = indexEntry?.author,
                incomingUpdated = indexEntry?.updated,
            ) + if (minVersionOverride && indexEntry != null) {
                "\n\n已越过最低版本要求：这个预设要求应用版本 v${indexEntry.minVersion} 以上，" +
                    "当前是 v${BuildConfig.VERSION_CODE}，导入后可能缺少它用到的功能。"
            } else {
                ""
            }
        AlertDialog.Builder(this)
            .setTitle("导入预设：${preset.name}")
            .setMessage(message)
            .setPositiveButton("应用") { _, _ ->
                PresetStore.addOrReplace(this, preset)
                AppSettings.setPresetName(this, preset.name)
                effectivePreset = preset
                refreshHomeState()
                toast(
                    "已导入预设：${preset.name}" +
                        if (minVersionOverride) "（已越过最低版本要求）" else "",
                )
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showSavePresetDialog() {
        val input = EditText(this).apply { hint = "预设名称，例如 我的横屏" }
        AlertDialog.Builder(this)
            .setTitle("保存当前设置为预设")
            .setMessage("targetSdk ${effectivePreset.targetSdk} · " +
                "${if (effectivePreset.orientation == ApkPackager.Orientation.LANDSCAPE) "横屏" else "竖屏"} · " +
                "图标 ${effectivePreset.iconChoice}")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                val name = input.text.toString().trim()
                if (name.isBlank()) {
                    toast("请输入预设名称")
                    return@setPositiveButton
                }
                val preset = effectivePreset.copy(name = name)
                PresetStore.addOrReplace(this, preset)
                AppSettings.setPresetName(this, name)
                effectivePreset = preset
                refreshHomeState()
                toast("预设已保存：$name")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showOutputFolderDialog() {
        val choices = arrayOf("应用私有目录", "下载/灵光打包（需全部文件访问）", "选择文件夹…（SAF）")
        AlertDialog.Builder(this)
            .setTitle("输出文件夹")
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> {
                        AppSettings.setOutputChoice(this, AppSettings.OUTPUT_PRIVATE)
                        refreshHomeState()
                    }
                    1 -> {
                        AppSettings.setOutputChoice(this, AppSettings.OUTPUT_DOWNLOADS)
                        refreshHomeState()
                        if (!AllFilesAccess.isGranted(this)) {
                            toast("需要授予“全部文件访问权限”才能写入下载目录")
                            AllFilesAccess.request(this)
                        }
                    }
                    2 -> pickSafTree.launch(null)
                }
            }
            .show()
    }

    /** Apply a finished background job to the current bundle (both
     * modes): the one-tap 提取并打包 flow runs in the service, so
     * this is how its APK reaches the current-bundle fields.
     * v1.14.0: no result card in the Compose home — the completion
     * is only logged, and the APK path is kept for the foreground
     * install/share flows. Runs on the UI thread. */
    private fun applyFinishedJobResults() {
        for (job in BatchService.queue.all()) {
            if (job.state != JobQueue.State.DONE) continue
            if (job.bundleDir.isBlank() || job.id in appliedJobIds) continue
            val dir = File(job.bundleDir)
            val meta = MetaJson.read(dir) ?: continue
            appliedJobIds.add(job.id)
            selectBundle(meta, dir)
            if (job.outputPath.isNotBlank()) {
                val f = File(job.outputPath)
                if (f.isFile) {
                    currentApkFile = f
                    currentApkUri = null
                } else {
                    currentApkUri = Uri.parse(job.outputPath)
                    currentApkFile = null
                }
                log("校验：${job.detail}")
            }
            log("完成：${meta.appName ?: job.spec.label}")
        }
        maybeAutoSync()
        // v1.12.0: a background job that failed for lack of the
        // all-files grant surfaces a NAMED error with a button to the
        // grant flow — once per job, never silently.
        for (job in BatchService.queue.all()) {
            if (job.state != JobQueue.State.FAILED) continue
            if (job.id in permissionFailureShownFor) continue
            if (!DeviceCompat.AllFilesAccess.isPermissionError(job.error)) continue
            permissionFailureShownFor.add(job.id)
            AllFilesGate.showPermissionFailure(this, job.error)
        }
    }

    /** v1.3.0: after a job finishes, sync the backup to Drive if the
     * user enabled auto-sync (and is signed in). Fire-and-forget, one
     * sync at a time; a failure only shows a short toast, never a popup.
     * v1.4.0: incremental sync (only changed files); a both-sides
     * conflict is left for the sync screen — auto-sync never picks a
     * side by itself. v1.6.0: auto-sync now applies the per-file
     * auto-merge (newer-mtime wins) instead of stopping; unresolvable
     * conflicts are deferred to the manual screen and logged, and
     * deletions are still never auto-applied. */
    private fun maybeAutoSync() {
        if (autoSyncRunning) return
        if (!DriveSync.isSignedIn(this) || !DriveSync.isAutoSyncEnabled(this)) return
        autoSyncRunning = true
        executor.execute {
            try {
                val result = DriveSync.syncNow(
                    this, filesDir,
                    extraFiles = DriveSyncActivity.collectExtras(this),
                    appVersion = BuildConfig.VERSION_NAME,
                    onExtraFile = { name, bytes -> DriveSyncActivity.restoreExtras(this, name, bytes) },
                    autoMerge = true,
                )
                runOnUiThread {
                    if (!result.ok) toast("Drive 自动同步失败：${result.message}")
                    else if (result.deferredConflicts.isNotEmpty()) {
                        toast("自动同步已合并，${result.deferredConflicts.size} 个冲突需在同步屏手动处理")
                    }
                }
            } finally {
                autoSyncRunning = false
            }
        }
    }

    /** Batch summary report when a multi-job batch finishes (shareable). */
    private fun maybeShowBatchSummary(jobs: List<JobQueue.JobRecord>) {        if (jobs.size < 2) return
        val ids = jobs.map { it.id }.toSet()
        if (ids == summaryShownFor) return
        if (jobs.any { it.state == JobQueue.State.QUEUED ||
                it.state == JobQueue.State.RUNNING || it.state == JobQueue.State.PAUSED }) return
        summaryShownFor = ids
        val summary = BatchService.queue.summary()
        val dialog = AlertDialog.Builder(this)
            .setTitle("批量完成：${summary.succeeded} 成功 / ${summary.failed} 失败")
            .setMessage(summary.format())
            .setPositiveButton("分享报告") { _, _ ->
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, summary.format())
                }
                startActivity(Intent.createChooser(intent, "分享批量报告"))
            }
            .setNegativeButton("关闭", null)
        // v1.12.0: a permission failure in the batch gets a button to
        // the grant flow, not just a line in the report.
        if (summary.failures.any { (_, reason) ->
                DeviceCompat.AllFilesAccess.isPermissionError(reason)
            }) {
            dialog.setNeutralButton("去授予权限") { _, _ -> AllFilesAccess.request(this) }
        }
        dialog.show()
    }

    // ---------------------------------------------------------------- package (foreground, single)

    // v1.14.0: no UI entry in the Compose home (no result card, no
    // package-name/version inputs) — kept for the foreground package
    // flow. The package name / version code are derived from the
    // current meta exactly as the old result card pre-filled them
    // (PackageNaming.packageFor / versionFromMeta), instead of being
    // read from the deleted etPackage / etVersion fields.
    private fun onPackageClicked() {
        val bundleDir = currentBundleDir
        val meta = currentMeta
        if (bundleDir == null || meta == null) {
            toast("先提取一个应用")
            return
        }
        val packageName = PackageNaming.packageFor(meta.appName, 0)
        val versionCode = PackageNaming.versionFromMeta(meta.version).first
        // v1.3.0: one shared validator (same rule the update flow uses).
        val nameCheck = PackageNameValidator.validate(packageName)
        if (!nameCheck.ok) {
            toast(nameCheck.error ?: "包名无效")
            return
        }
        // Pre-flight warning (warn, never block — v1.12.0: a status
        // line, not a blocking dialog).
        AllFilesGate.ensure(this) {
            CompatibilityActivity.preflightWarning(this)?.let { showCompatWarningInline(it) }
            doForegroundPackage(bundleDir, meta, packageName, versionCode)
        }
    }

    private fun doForegroundPackage(
        bundleDir: File,
        meta: ShareMeta,
        packageName: String,
        versionCode: Int,
    ) {
        setForegroundBusy(true)
        executor.execute {
            try {
                val preset = effectivePreset
                val template = copyTemplateAsset(preset.targetSdk, preset.orientation)
                val iconPng = when (preset.iconChoice) {
                    "CUSTOM" -> AppSettings.getCustomIconUri(this)?.let { uri ->
                        contentResolver.openInputStream(Uri.parse(uri))?.use { input ->
                            val bitmap = BitmapFactory.decodeStream(input)
                                ?: throw IllegalStateException("自定义图标无法解码")
                            IconUtil.makeLauncherIconPng(bitmap)
                        }
                    }
                    "NONE" -> null
                    else -> ApkPackager.findCover(bundleDir)?.let { cover ->
                        IconUtil.makeLauncherIconPng(cover)
                    }
                }
                val keystoreFile = File(filesDir, "keystore.p12")
                val key = Signing.loadOrCreateKeystore(
                    keystoreFile,
                    "lingguang-toolkit".toCharArray(),
                )
                val versionName = "1.0.$versionCode"
                val safeName = (meta.appName ?: "app").replace(Regex("[\\\\/:*?\"<>|]"), "_")
                val staged = File(cacheDir, "${safeName}_${versionName}.apk")
                val result = ApkPackager.packageApk(
                    templateApk = template,
                    request = ApkPackager.Request(
                        packageName = packageName,
                        versionCode = versionCode,
                        versionName = versionName,
                        appLabel = meta.appName ?: "灵光应用",
                        bundleDir = bundleDir,
                        iconPng = iconPng,
                        targetSdk = preset.targetSdk,
                        orientation = preset.orientation,
                    ),
                    signingKey = key,
                    outApk = staged,
                    workDir = File(cacheDir, "pkgwork"),
                )
                // On-device integrity check (badging + signature + zipalign).
                val integrity = IntegrityCheck.verify(staged)
                val published = OutputDirs.publish(this, staged, "${safeName}_${versionName}.apk")
                // v1.13.0: the `webapp.*` bridge warning goes in the
                // log — never silently ship a game whose bridge calls
                // would throw at runtime. (The old result-card line
                // is gone with the card.)
                val webappWarning = result.webappScan.warningLine()
                runOnUiThread {
                    currentApkFile = published.file
                    currentApkUri = published.uri
                    setForegroundBusy(false)
                }
                log(
                    "打包完成：${staged.name}（${staged.length()} B，打包耗时 ${result.phaseMillis}）\n" +
                    "包名 $packageName，webapp ${result.webappFiles} 个文件，" +
                    "移除了 ${result.permissionsRemoved.size} 个权限\n" +
                    "校验：${integrity.summaryLine()}" +
                    (webappWarning?.let { "\n$it" } ?: ""),
                )
                if (!integrity.ok) {
                    log("警告：打包校验未通过，请看任务日志")
                }
            } catch (e: Exception) {
                log("打包失败：${e.message}")
                runOnUiThread {
                    setForegroundBusy(false)
                    // v1.12.0: a permission failure gets the named
                    // error + settings button, not just a log line.
                    if (DeviceCompat.AllFilesAccess.isPermissionError(e)) {
                        AllFilesGate.showPermissionFailure(this, e.message)
                    }
                }
            }
        }
    }

    private fun copyTemplateAsset(
        targetSdk: Int,
        orientation: ApkPackager.Orientation,
    ): File {
        val assetName = ApkPackager.templateAssetFor(targetSdk, orientation)
        val out = File(cacheDir, assetName)
        if (!out.exists()) {
            assets.open(assetName).use { input ->
                out.outputStream().use { input.copyTo(it) }
            }
        }
        return out
    }

    // ---------------------------------------------------------------- share / install / preview

    private fun onPreviewClicked() {
        val bundleDir = currentBundleDir ?: return
        val meta = currentMeta
        val port = PreviewServerHolder.start(bundleDir)
        val intent = Intent(this, PreviewActivity::class.java)
        intent.putExtra(PreviewActivity.EXTRA_URL, "http://127.0.0.1:$port/index.html")
        // v1.4.0: the preview names the exact packaging settings it
        // stands for (targetSdk/orientation/package) so the user can
        // see the bundle as it will be packaged, and share its card.
        intent.putExtra(PreviewActivity.EXTRA_BUNDLE_DIR, bundleDir.absolutePath)
        intent.putExtra(PreviewActivity.EXTRA_APP_NAME, meta?.appName ?: bundleDir.name)
        intent.putExtra(PreviewActivity.EXTRA_VERSION, meta?.version ?: "")
        intent.putExtra(PreviewActivity.EXTRA_SIZE, BundleLibrary.formatSize(BundleLibrary.dirSize(bundleDir)))
        val segment = PackageNaming.deriveSegment(meta?.appName ?: bundleDir.name)
        intent.putExtra(
            PreviewActivity.EXTRA_PACKAGE_NAME,
            segment?.let { "${effectivePreset.packagePrefix}.$it" }
                ?: PackageNaming.packageFor(meta?.appName, 0),
        )
        intent.putExtra(PreviewActivity.EXTRA_TARGET_SDK, effectivePreset.targetSdk)
        intent.putExtra(PreviewActivity.EXTRA_ORIENTATION, effectivePreset.orientation.name)
        intent.putExtra(PreviewActivity.EXTRA_PRESET_NAME, effectivePreset.name)
        startActivity(intent)
    }

    private fun onShareZipClicked() {
        val bundleDir = currentBundleDir ?: return
        val meta = currentMeta ?: return
        // v1.12.0: publishing the ZIP goes to the chosen output folder —
        // gate on the grant first.
        // v1.14.0: no UI entry (ZIP export lives in the Library now);
        // kept as-is minus the old setBusy calls (no home buttons to
        // disable from here — busy only tracks the foreground
        // extract/package flows).
        AllFilesGate.ensure(this) {
            executor.execute {
                try {
                    val staged = File(cacheDir, "${meta.appName ?: "app"}_源码.zip")
                    ZipExport.exportBundle(bundleDir, staged) { msg -> log(msg) }
                    val published = OutputDirs.publish(this, staged, staged.name)
                    runOnUiThread {
                        currentZipFile = published.file
                        currentZipUri = published.uri
                    }
                    log("ZIP 源码已生成：${staged.name}（${staged.length()} B）")
                    sharePublished(published.file, published.uri, "application/zip", "分享 ZIP 源码")
                } catch (e: Exception) {
                    log("导出 ZIP 失败：${e.message}")
                    runOnUiThread {
                        if (DeviceCompat.AllFilesAccess.isPermissionError(e)) {
                            AllFilesGate.showPermissionFailure(this, e.message)
                        }
                    }
                }
            }
        }
    }

    private fun onInstallClicked() {
        val uri = currentApkFile?.let {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", it)
        } ?: currentApkUri ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            toast("请先在设置里允许本应用安装未知应用")
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            intent.data = Uri.parse("package:$packageName")
            startActivity(intent)
            return
        }
        val intent = Intent(Intent.ACTION_VIEW)
        intent.setDataAndType(uri, "application/vnd.android.package-archive")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(intent)
    }

    private fun onShareApkClicked() {
        sharePublished(
            currentApkFile, currentApkUri,
            "application/vnd.android.package-archive", "分享 APK",
        )
    }

    private fun sharePublished(file: File?, uri: Uri?, mime: String, title: String) {
        val shareUri = file?.let {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", it)
        } ?: uri ?: return
        val intent = Intent(Intent.ACTION_SEND)
        intent.type = mime
        intent.putExtra(Intent.EXTRA_STREAM, shareUri)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, title))
    }

    // ---------------------------------------------------------------- helpers

    /** v1.14.0: the log view (tvLog) is gone with the old UI, so log
     * lines are kept in an in-memory ring buffer (last 200 lines)
     * instead of on screen. Call sites are unchanged. */
    private val logLines = ArrayDeque<String>()

    private fun log(msg: String) {
        // Called from worker threads too; guard the buffer.
        synchronized(logLines) {
            logLines.addAll(msg.split("\n"))
            while (logLines.size > 200) logLines.removeFirst()
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
