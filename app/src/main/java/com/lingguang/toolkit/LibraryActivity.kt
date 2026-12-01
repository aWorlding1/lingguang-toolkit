package com.lingguang.toolkit

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.documentfile.provider.DocumentFile
import com.lingguang.toolkit.core.apk.Signing
import com.lingguang.toolkit.core.drive.DriveBackup
import com.lingguang.toolkit.core.extract.MetaJson
import com.lingguang.toolkit.core.extract.PackageNaming
import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.library.BundleLibrary
import com.lingguang.toolkit.core.library.ChainedInstall
import com.lingguang.toolkit.core.library.ReinstallPlan
import com.lingguang.toolkit.ui.FileAction
import com.lingguang.toolkit.ui.FileItemUi
import com.lingguang.toolkit.ui.FileKind
import com.lingguang.toolkit.ui.InstalledActions
import com.lingguang.toolkit.ui.InstalledScreen
import com.lingguang.toolkit.ui.InstalledUi
import com.lingguang.toolkit.ui.LibraryActions
import com.lingguang.toolkit.ui.LibraryScreen
import com.lingguang.toolkit.ui.LibraryUiState
import com.lingguang.toolkit.ui.LingguangTheme
import com.lingguang.toolkit.ui.MainScaffold
import com.lingguang.toolkit.ui.MainTab
import com.lingguang.toolkit.ui.OverflowMenu
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Bundle library (v1.2.0, Pro mode) + installed apps (v1.4.0), wired
 * to Claude's Compose UI in v1.14.0 (route A: this Activity stays the
 * host; MainScaffold renders LibraryScreen or InstalledScreen by
 * [installedTab]).
 *
 * State lives in the Activity (no ViewModel exists in this app):
 * [libraryState] / [installedItems] are Compose state rebuilt from
 * the real sources by [refresh] — called from onCreate, onResume,
 * the queue listener, and after every action. All business logic
 * (re-package, update / reinstall chains, install chain, import,
 * backup/restore, verification) is unchanged from the View version;
 * only the row View builders (bundleRow / outputRow / installedRow)
 * are gone, replaced by data mapping to FileItemUi / InstalledUi.
 */
class LibraryActivity : AppCompatActivity() {

    companion object {
        /** v1.6.0: open directly on the 已安装 tab (update-prompt notification). */
        const val EXTRA_OPEN_INSTALLED_TAB = "open_installed_tab"
    }

    private val executor = Executors.newSingleThreadExecutor()
    private var query: String = ""
    /** v1.4.0: library tabs — bundles/outputs vs installed apps.
     * Compose state so switching tabs recomposes the scaffold. */
    private var installedTab by mutableStateOf(false)

    /** Compose state for Claude's LibraryScreen, rebuilt by [refreshLibrary]. */
    private var libraryState by mutableStateOf(LibraryUiState())
    /** Compose state for Claude's InstalledScreen, rebuilt by [refreshInstalled]. */
    private var installedItems by mutableStateOf<List<InstalledUi>>(emptyList())

    /**
     * v1.5.0: chained update-all install — the update jobs this run
     * enqueued (job id → package name) plus the plan they came from.
     * The queue listener fires when every one of them is terminal;
     * then the install chain starts (one install intent at a time).
     */
    private var pendingUpdateJobs: List<Pair<String, String>> = emptyList()
    private var pendingUpdatePlan: com.lingguang.toolkit.core.library.UpdateAll.Plan? = null
    private var installSteps: List<ChainedInstall.InstallStep> = emptyList()
    private var installIndex: Int = 0
    private val installResults = ArrayList<String>()
    private var installSkipped: List<ChainedInstall.Skipped> = emptyList()

    /**
     * v1.6.0: cert-mismatch one-tap reinstall — the package job
     * enqueued for the reinstall (job id → plan), then the uninstall
     * intent, then the install intent of the newly packaged APK.
     * The new APK is packaged FIRST; uninstall+install only start
     * once the job is DONE with an APK.
     */
    private var pendingReinstallJobId: String? = null
    private var pendingReinstallPlan: com.lingguang.toolkit.core.library.ReinstallPlan.Plan? = null
    private var pendingReinstallApk: File? = null
    /** v1.7.0: the single-reinstall packaging job id, kept for the
     * per-job log (install outcomes are logged into it). */
    private var pendingReinstallJobLogId: String? = null

    /**
     * v1.7.0: batch reinstall-all for cert-mismatch apps — the
     * package jobs enqueued for the batch (job id → package name)
     * plus the plan they came from. The queue listener fires when
     * every one of them is terminal; then the uninstall → install
     * chain runs PER APP (one app fully done before the next starts).
     */
    private var pendingReinstallAllJobs: List<Pair<String, String>> = emptyList()
    private var pendingReinstallAllPlan: com.lingguang.toolkit.core.library.ReinstallPlan.AllResult? = null
    private var reinstallSteps: List<com.lingguang.toolkit.core.library.ReinstallPlan.ChainStep> = emptyList()
    private var reinstallIndex: Int = 0
    private val reinstallResults = ArrayList<String>()
    private var reinstallSkipped: List<com.lingguang.toolkit.core.library.ReinstallPlan.Skipped> = emptyList()
    private var reinstallAllActive: Boolean = false
    private var currentReinstallStepApk: File? = null

    /**
     * v1.7.0: PackageInstaller session results arrive via a broadcast
     * (SessionInstaller.ACTION_INSTALL_RESULT). Each committed session
     * registers its continuation here (session id → handler); the
     * receiver parses the definitive install result (STATUS_SUCCESS
     * vs the exact failure status/reason) and runs it. A session
     * whose callback never arrives is treated as abandoned after
     * 120 s (see launchInstall) so the chain can never stall forever.
     */
    private val sessionCallbacks = HashMap<Int, (SessionInstaller.CallbackResult) -> Unit>()
    private val installResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val result = SessionInstaller.parseResult(intent) ?: return
            sessionCallbacks.remove(result.sessionId)?.invoke(result)
        }
    }

    /**
     * v1.7.0: the ACTION_VIEW fallback's continuation (resultCode →
     * nothing — the install intent's result is unreliable, so the
     * continuation only records that and moves on). Set by
     * launchInstall when sessions are unavailable; cleared by
     * onInstallResult.
     */
    private var fallbackAfterInstall: ((Int) -> Unit)? = null
    /** v1.7.0: package name → packaging job id, so install outcomes
     * (success / exact session failure) can be logged into the
     * per-job log (JobLogStore) instead of a generic message. */
    private var installJobIds: Map<String, String> = emptyMap()

    /** v1.9.0: per-APK verification results (keyed by the output's
     * file path or Uri string), so a result survives refresh() —
     * verification itself is pure core (ApkVerifier: the same
     * manifest / signature / alignment checks the self-check runs).
     * No Compose slot in v1.14.0: [verifyOutput]/[shareVerification]
     * stay in code with no UI entry (wiring-map §10-16). */
    private val apkVerificationResults =
        HashMap<String, com.lingguang.toolkit.core.apk.ApkVerifier.Report>()

    private val uninstallLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) {
            onUninstallResult()
        }

    private val queueListener = {
        runOnUiThread {
            onQueueChanged()
            refresh()
        }
    }

    /** The install intent's result — one step finishes, the next starts. */
    private val installLauncher =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { result ->
            onInstallResult(result.resultCode)
        }

    private val pickZip = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) importZip(uri)
    }
    private val pickFolder = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) importFolder(uri)
    }
    private val pickRestoreZip = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) restoreBackup(uri)
    }

    /** Claude's LibraryScreen callbacks (wiring-map §2.2–2.3). */
    private val libraryActions = LibraryActions(
        onQueryChange = { q ->
            query = q
            refreshLibrary()
        },
        onFileAction = { id, action -> onFileAction(id, action) },
        onGoExtract = { goHome() },
    )

    /** Claude's InstalledScreen callbacks (wiring-map §2.4). */
    private val installedActions = InstalledActions(
        onUpdate = { pkg -> onInstalledUpdate(pkg) },
        onGoPack = { goHome() },
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v1.6.0: the update-prompt notification opens the 已安装 tab directly.
        installedTab = intent.getBooleanExtra(EXTRA_OPEN_INSTALLED_TAB, false)
        setContent {
            LingguangTheme {
                MainScaffold(
                    selected = if (installedTab) MainTab.Installed else MainTab.Library,
                    onSelect = { tab ->
                        when (tab) {
                            MainTab.Home -> goHome()
                            MainTab.Library -> openBundlesTab()
                            MainTab.Installed -> openInstalledTab()
                            MainTab.Sync -> startActivity(Intent(this, DriveSyncActivity::class.java))
                        }
                    },
                    title = if (installedTab) "已安装的应用" else "素材库",
                    actions = {
                        if (!installedTab) {
                            // The OverflowMenu's 4 items are the ONLY
                            // import/backup/restore entry in the whole
                            // app after wiring (wiring-map §2.5).
                            OverflowMenu(
                                listOf(
                                    "导入本地 ZIP 包" to { pickZip.launch("application/zip") },
                                    "导入本地文件夹" to { pickFolder.launch(null) },
                                    "备份全部" to { backup() },
                                    "恢复备份" to { pickRestoreZip.launch("application/zip") },
                                ),
                            )
                        }
                    },
                ) { inner ->
                    if (installedTab) {
                        InstalledScreen(installedItems, installedActions, Modifier.padding(inner))
                    } else {
                        LibraryScreen(libraryState, libraryActions, Modifier.padding(inner))
                    }
                }
            }
        }
        // v1.7.0: PackageInstaller session results (definitive install
        // outcome per session) arrive via this dynamic receiver.
        ContextCompat.registerReceiver(
            this, installResultReceiver,
            IntentFilter(SessionInstaller.ACTION_INSTALL_RESULT),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        BatchService.addListener(queueListener)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(installResultReceiver) }
        BatchService.removeListener(queueListener)
        executor.shutdownNow()
        super.onDestroy()
    }

    /** v1.8.0: bottom navigation switches tabs without relaunching. */
    fun openBundlesTab() {
        installedTab = false
        refresh()
    }

    /** v1.8.0: bottom navigation switches tabs without relaunching. */
    fun openInstalledTab() {
        installedTab = true
        refresh()
    }

    /** Bottom-nav Home tab (same intent as UiKit.wireBottomNav). */
    private fun goHome() {
        startActivity(
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            },
        )
    }

    // ---------------------------------------------------------------- list

    /** Rebuild both Compose states from the real sources. */
    private fun refresh() {
        refreshLibrary()
        refreshInstalled()
    }

    /** Build LibraryUiState from BundleLibrary + OutputDirs (§2.1).
     * NOTE (v1.14.0 wiring): the search box filters BOTH bundles and
     * outputs by name (contains, ignoreCase). The old View UI only
     * filtered bundles — filtering outputs too is a deliberate small
     * behaviour addition, since Claude's LibraryScreen has a single
     * search box over both lists. */
    private fun refreshLibrary() {
        val bundlesDir = File(filesDir, "bundles")
        val stats = BundleLibrary.storageStats(bundlesDir, outputDirForStats())
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val bundles = BundleLibrary.scanBundles(bundlesDir)
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
            .map { info ->
                FileItemUi(
                    id = info.dir.absolutePath,
                    name = info.name + (info.version?.let { " v$it" } ?: ""),
                    sizeText = "${info.files} 个文件 · ${BundleLibrary.formatSize(info.bytes)}",
                    timeText = dateFormat.format(Date(info.modifiedMillis)),
                    kind = FileKind.Bundle,
                )
            }
        val outputs = OutputDirs.listOutputs(this)
            .filter { query.isBlank() || it.name.contains(query, ignoreCase = true) }
            .map { out ->
                FileItemUi(
                    id = out.file?.absolutePath ?: out.uri?.toString() ?: out.name,
                    name = out.name,
                    sizeText = BundleLibrary.formatSize(out.size),
                    timeText = dateFormat.format(Date(out.modifiedMillis)),
                    kind = when {
                        out.name.endsWith(".apk") -> FileKind.Apk
                        // Other suffixes have no Apk slot: like the old
                        // openOutput fallback they go through share.
                        else -> FileKind.Zip
                    },
                )
            }
        libraryState = LibraryUiState(
            query = query,
            bundleCount = stats.bundleCount,
            outputCount = stats.outputCount,
            totalSizeText = BundleLibrary.formatSize(stats.totalBytes),
            bundles = bundles,
            outputs = outputs,
        )
    }

    /** Dispatch one LibraryScreen FileAction (wiring-map §2.3).
     * The id is a bundle dir absolutePath, or an output's file
     * absolutePath (or Uri string for SAF outputs). */
    private fun onFileAction(id: String, action: FileAction) {
        val dir = File(id)
        if (dir.isDirectory) {
            when (action) {
                // Pack = re-package the bundle (NOT the Installed-tab
                // "update": that is a different job with
                // packageNameOverride/versionCodeOverride, §10-11).
                FileAction.Pack -> repackageBundle(dir)
                FileAction.Share -> shareBundleZip(dir)
                FileAction.Delete -> {
                    dir.deleteRecursively()
                    HistoryStore.remove(this, dir.absolutePath)
                    refresh()
                }
                // Bundles never offer Install in Claude's menu.
                FileAction.Install -> Unit
            }
            return
        }
        val out = OutputDirs.listOutputs(this)
            .firstOrNull { (it.file?.absolutePath ?: it.uri?.toString() ?: it.name) == id }
            ?: return
        when (action) {
            FileAction.Install -> openOutput(out)
            FileAction.Share -> shareOutput(out)
            FileAction.Delete -> {
                if (out.file != null) out.file.delete()
                else out.uri?.let { DocumentFile.fromSingleUri(this, it)?.delete() }
                apkVerificationResults.remove(id)
                refresh()
            }
            // Outputs never offer Pack in Claude's menu.
            FileAction.Pack -> Unit
        }
    }

    /** Bundle menu "打包成 APK": re-package with the active preset
     * (same enqueue as the old bundle row's 重新打包 button). */
    private fun repackageBundle(dir: File) {
        // v1.13.0: pre-extraction gate — a PACKAGE job publishes to
        // the chosen output folder; prompt for the grant FIRST.
        AllFilesGate.ensure(this) {
            BatchService.enqueue(
                this,
                JobQueue.JobSpec(
                    label = BundleLibrary.splitName(dir.name).first,
                    kind = JobQueue.Kind.PACKAGE,
                    input = dir.absolutePath,
                    presetName = AppSettings.getPresetName(this),
                ),
            )
            toast("已加入打包队列：${dir.name}")
        }
    }

    /** Bundle "预览" (v1.4.0): render the bundle in a WebView exactly
     * as it will be packaged, with a shareable app card. No Claude
     * slot in v1.14.0 — kept in code, no UI entry (§10-16). */
    private fun previewBundle(dir: File, name: String, version: String?, bytes: Long) {
        val port = PreviewServerHolder.start(dir)
        val preset = PresetStore.active(this)
        val intent = Intent(this, PreviewActivity::class.java).apply {
            putExtra(PreviewActivity.EXTRA_URL, "http://127.0.0.1:$port/index.html")
            putExtra(PreviewActivity.EXTRA_BUNDLE_DIR, dir.absolutePath)
            putExtra(PreviewActivity.EXTRA_APP_NAME, name)
            putExtra(PreviewActivity.EXTRA_VERSION, version ?: "")
            putExtra(PreviewActivity.EXTRA_SIZE, BundleLibrary.formatSize(bytes))
            val seg = PackageNaming.deriveSegment(name)
            putExtra(
                PreviewActivity.EXTRA_PACKAGE_NAME,
                seg?.let { "${preset.packagePrefix}.$it" } ?: PackageNaming.packageFor(name, 0),
            )
            putExtra(PreviewActivity.EXTRA_TARGET_SDK, preset.targetSdk)
            putExtra(PreviewActivity.EXTRA_ORIENTATION, preset.orientation.name)
            putExtra(PreviewActivity.EXTRA_PRESET_NAME, preset.name)
        }
        startActivity(intent)
    }

    /** Output "验证" (v1.9.0): re-run the manifest / signature /
     * alignment checks on a packaged APK (core ApkVerifier). No
     * Claude slot in v1.14.0 — kept in code, no UI entry (§10-16). */
    private fun verifyOutput(out: OutputDirs.OutputFile) {
        val apkFile = out.file ?: return
        val verifyKey = apkFile.absolutePath
        executor.execute {
            val report = com.lingguang.toolkit.core.apk.ApkVerifier.verify(apkFile)
            apkVerificationResults[verifyKey] = report
            runOnUiThread { toast(verificationSummary(report)) }
        }
    }

    // ------------------------------------------------------- installed tab (v1.4.0)

    /**
     * v1.5.0: one shared computation of the update-all plan (installed
     * com.flashapp.* apps + newest bundle per package, core
     * UpdateAll.plan) — the tab badge, the installed list, and
     * [updateAllAndInstall] all use it, so the count on the tab can
     * never disagree with the list.
     * v1.7.0: the installed-apps + bundle refs are factored out so
     * the cert-mismatch reinstall-all plan (core ReinstallPlan
     * .planAll) is computed from exactly the same inputs.
     */
    private fun installedAppsAndBundles(): Pair<
        List<com.lingguang.toolkit.core.library.UpdateAll.InstalledApp>,
        List<com.lingguang.toolkit.core.library.UpdateAll.BundleRef>,
    > {
        val bundlesDir = File(filesDir, "bundles")
        val presetPrefix = PresetStore.active(this).packagePrefix
        val bundleRefs = BundleLibrary.scanBundles(bundlesDir).flatMap { info ->
            val meta = MetaJson.read(info.dir)
            val (code, _) = PackageNaming.versionFromMeta(meta?.version ?: info.version)
            val candidates = setOf(
                "$presetPrefix.${info.name}",
                PackageNaming.packageFor(info.name, 0),
                "com.flashapp.${info.name}",
            )
            candidates.map { pkg ->
                com.lingguang.toolkit.core.library.UpdateAll.BundleRef(pkg, code, info.dir.absolutePath)
            }
        }
        // Package visibility (Android 11+, API 30): getInstalledPackages
        // only returns packages visible through the manifest <queries>
        // — v1.14.0 declares an intent query (MAIN + LAUNCHER) plus
        // com.google.android.webview by name, so launchable apps such
        // as com.flashapp.* qualify. Without that declaration this
        // would return only this app's own package and the Installed
        // tab would look empty. Do NOT switch to QUERY_ALL_PACKAGES.
        // NOT verified on API 30+ hardware (no device/emulator here).
        @Suppress("DEPRECATION")
        val installedPkgs = packageManager.getInstalledPackages(0)
            .filter { it.packageName.startsWith("com.flashapp.") }
        val installed = installedPkgs.map { info ->
            com.lingguang.toolkit.core.library.UpdateAll.InstalledApp(
                packageName = info.packageName,
                versionCode = PackageInfoCompat.getLongVersionCode(info).toInt(),
                certMatches = !installedCertMismatch(info.packageName),
            )
        }
        return installed to bundleRefs
    }

    private fun computeUpdatePlan(): com.lingguang.toolkit.core.library.UpdateAll.Plan {
        val (installed, bundleRefs) = installedAppsAndBundles()
        return com.lingguang.toolkit.core.library.UpdateAll.plan(installed, bundleRefs)
    }

    /** v1.7.0: the cert-mismatch half of [更新全部] — same inputs as
     * [computeUpdatePlan], so an app is covered by exactly one plan. */
    private fun computeReinstallPlan(): com.lingguang.toolkit.core.library.ReinstallPlan.AllResult {
        val (installed, bundleRefs) = installedAppsAndBundles()
        return com.lingguang.toolkit.core.library.ReinstallPlan.planAll(installed, bundleRefs)
    }

    /** v1.5.0: "已安装 (3 可更新)" — cert-mismatch apps are excluded
     * from the count by UpdateAll.plan (they show the uninstall-first
     * warning instead) and up-to-date apps are never counted.
     * v1.7.0: [更新全部] now also covers cert-mismatch apps (batch
     * reinstall), so the badge counts them too.
     * v1.14.0: no Compose slot for the badge (MainScaffold has none),
     * so this is kept in code with no UI entry. */
    private fun updateBadgeText(): String {
        // Cheap enough to compute on every refresh: one PackageManager
        // query + one bundle scan.
        val count = runCatching {
            computeUpdatePlan().updates.size + computeReinstallPlan().plans.size
        }.getOrDefault(0)
        return if (count > 0) "已安装 ($count 可更新)" else "已安装"
    }

    /** Installed com.flashapp.* apps on this phone, with the newest
     * bundle matched per package (core UpdateAll.plan) — mapped to
     * Claude's InstalledUi (§2.4). version = versionName ONLY
     * (versionCode is used for the update decision, not displayed). */
    private fun refreshInstalled() {
        // Package visibility (Android 11+, API 30): same <queries>
        // dependency as installedAppsAndBundles() above — without the
        // manifest's intent query (MAIN + LAUNCHER) this returns only
        // this app's own package. Do NOT switch to QUERY_ALL_PACKAGES.
        // NOT verified on API 30+ hardware (no device/emulator here).
        @Suppress("DEPRECATION")
        val installedPkgs = packageManager.getInstalledPackages(0)
            .filter { it.packageName.startsWith("com.flashapp.") }
            .sortedBy { it.packageName }
        if (installedPkgs.isEmpty()) {
            installedItems = emptyList()
            return
        }
        val plan = computeUpdatePlan()
        val reinstallPlan = computeReinstallPlan()
        val updatePkgs = plan.updates.map { it.packageName }.toSet()
        val reinstallPkgs = reinstallPlan.plans.map { it.packageName }.toSet()
        installedItems = installedPkgs.map { info ->
            val label = runCatching { info.applicationInfo?.loadLabel(packageManager)?.toString() }
                .getOrNull() ?: info.packageName
            InstalledUi(
                id = info.packageName,
                name = label,
                version = info.versionName ?: "",
                hasUpdate = info.packageName in updatePkgs || info.packageName in reinstallPkgs,
            )
        }
    }

    /**
     * Claude's InstalledScreen has ONE "更新" button per app, but the
     * old UI had two paths (§2.4, §10-10): a normal update goes
     * through [enqueueUpdate]; a cert-mismatch app has no UpdatePlan
     * and must go through [startReinstall] instead — which includes
     * the data-loss warning ("卸载会清除该应用的数据，无法恢复")
     * and the uninstall → install chain. hasUpdate covers both
     * plans, so dispatch here is: UpdatePlan present → enqueueUpdate,
     * otherwise → startReinstall.
     */
    private fun onInstalledUpdate(pkg: String) {
        val update = computeUpdatePlan().updates.firstOrNull { it.packageName == pkg }
        if (update != null) {
            enqueueUpdate(update)
            return
        }
        val installedCode = runCatching {
            @Suppress("DEPRECATION")
            PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(pkg, 0)).toInt()
        }.getOrNull() ?: return
        startReinstall(pkg, installedCode)
    }

    /** Newest bundle for one package (for the reinstall plan). */
    private fun newestBundleRef(pkg: String): com.lingguang.toolkit.core.library.UpdateAll.BundleRef? {
        val bundlesDir = File(filesDir, "bundles")
        val presetPrefix = PresetStore.active(this).packagePrefix
        val refs = BundleLibrary.scanBundles(bundlesDir).flatMap { info ->
            val meta = MetaJson.read(info.dir)
            val (code, _) = PackageNaming.versionFromMeta(meta?.version ?: info.version)
            val candidates = setOf(
                "$presetPrefix.${info.name}",
                PackageNaming.packageFor(info.name, 0),
                "com.flashapp.${info.name}",
            )
            candidates.filter { it == pkg }.map {
                com.lingguang.toolkit.core.library.UpdateAll.BundleRef(pkg, code, info.dir.absolutePath)
            }
        }
        return refs.maxByOrNull { it.bundleVersionCode }
    }

    /**
     * v1.6.0: cert-mismatch one-tap reinstall. Confirms PLAINLY that
     * uninstalling deletes the app's data ("卸载会清除该应用的数据，
     * 无法恢复"), then packages the new APK first (same package name,
     * versionCode per UpdateFlow.decide) — uninstall + install only
     * start once the packaging job is DONE with an APK.
     */
    private fun startReinstall(pkg: String, installedVersionCode: Int) {
        if (pendingReinstallJobId != null) {
            toast("正在准备另一个重装，请稍等")
            return
        }
        // v1.7.0: a batch reinstall-all in flight owns the shared
        // uninstall launcher — don't start a single reinstall under it.
        if (pendingReinstallAllJobs.isNotEmpty() || reinstallAllActive) {
            toast("正在批量卸载重装，请稍等")
            return
        }
        val result = com.lingguang.toolkit.core.library.ReinstallPlan.plan(
            pkg, installedVersionCode, certMatches = false, newestBundleRef(pkg),
        )
        val plan = result.plan
        if (plan == null) {
            toast("无法卸载重装：${result.skipped?.reason ?: "未知原因"}")
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("卸载重装 $pkg")
            .setMessage(
                "卸载会清除该应用的数据，无法恢复。\n\n" +
                "先按新 bundle 打包一个 versionCode ${plan.resolvedVersionCode}（${plan.resolvedVersionName}）的新 APK，" +
                "打包好后卸载旧应用，再安装新 APK。确定继续吗？",
            )
            .setPositiveButton("卸载重装") { _, _ ->
                // v1.13.0: pre-extraction gate — this PACKAGE job
                // publishes to the chosen output folder; prompt for
                // the grant FIRST instead of failing at publish time.
                AllFilesGate.ensure(this) {
                    pendingReinstallPlan = plan
                    val rec = BatchService.enqueue(
                        this,
                        JobQueue.JobSpec(
                            label = "$pkg 卸载重装",
                            kind = JobQueue.Kind.PACKAGE,
                            input = plan.bundleDirPath,
                            presetName = AppSettings.getPresetName(this),
                            packageNameOverride = plan.packageName,
                            versionCodeOverride = plan.resolvedVersionCode,
                        ),
                    )
                    pendingReinstallJobId = rec.id
                    pendingReinstallJobLogId = rec.id
                }
                toast("正在打包新版本，打包好后自动卸载重装")
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** Queue listener: also drives the reinstall chain (package →
     * uninstall → install) once its packaging job is terminal. */
    private fun onReinstallJobChanged() {
        val jobId = pendingReinstallJobId ?: return
        val plan = pendingReinstallPlan ?: return
        val job = BatchService.queue.find(jobId) ?: return
        if (job.state == JobQueue.State.QUEUED || job.state == JobQueue.State.RUNNING ||
            job.state == JobQueue.State.PAUSED
        ) return
        pendingReinstallJobId = null
        if (job.state != JobQueue.State.DONE || job.outputPath.isBlank()) {
            pendingReinstallPlan = null
            toast("卸载重装失败：打包未完成（${job.error ?: "任务${job.state}"}），旧应用未动")
            return
        }
        val staged = stageApkForInstall(job.outputPath)
        if (staged == null) {
            pendingReinstallPlan = null
            toast("卸载重装失败：找不到打包好的 APK，旧应用未动")
            return
        }
        pendingReinstallApk = staged
        toast("新版本已打包好，正在卸载旧应用…")
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:${plan.packageName}")
        }
        uninstallLauncher.launch(intent)
    }

    /** The uninstall intent returned — install the new APK only when
     * the old app is actually gone (ACTION_DELETE can return without
     * uninstalling when the user cancels). v1.7.0: the batch
     * reinstall-all chain reuses this launcher (reinstallAllActive);
     * installs go through PackageInstaller sessions (launchInstall),
     * not the old ACTION_VIEW intent. */
    private fun onUninstallResult() {
        // v1.7.0: batch reinstall-all — one app at a time.
        if (reinstallAllActive) {
            val step = reinstallSteps.getOrNull(reinstallIndex) ?: return
            val apk = currentReinstallStepApk
            if (apk == null) {
                reinstallResults.add("${step.packageName}：找不到打包好的 APK，旧应用未动")
                reinstallIndex++
                reinstallNext()
                return
            }
            val stillInstalled = runCatching {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(step.packageName, 0)
            }.isSuccess
            if (stillInstalled) {
                logToJob(installJobIds[step.packageName], "${step.packageName}：卸载未完成（旧应用还在），未安装新版本")
                reinstallResults.add("${step.packageName}：卸载未完成（旧应用还在），未安装新版本")
                reinstallIndex++
                reinstallNext()
                return
            }
            if (!packageManager.canRequestPackageInstalls()) {
                logToJob(installJobIds[step.packageName], "${step.packageName}：未允许安装未知应用，旧应用已卸载")
                reinstallResults.add("${step.packageName}：未允许安装未知应用（旧应用已卸载，请去设置里允许后再点一次「更新全部并安装」）")
                reinstallIndex++
                reinstallNext()
                return
            }
            toast("旧应用已卸载，正在安装新版本 ${reinstallIndex + 1}/${reinstallSteps.size}：${step.packageName}")
            launchInstall(apk, step.packageName, installJobIds[step.packageName]) { _, detail ->
                reinstallResults.add(detail)
                reinstallIndex++
                reinstallNext()
            }
            return
        }
        val plan = pendingReinstallPlan ?: return
        val apk = pendingReinstallApk ?: return
        val stillInstalled = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(plan.packageName, 0)
        }.isSuccess
        if (stillInstalled) {
            pendingReinstallPlan = null
            pendingReinstallApk = null
            pendingReinstallJobLogId = null
            toast("卸载未完成，旧应用还在，未安装新版本")
            refresh()
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            pendingReinstallPlan = null
            pendingReinstallApk = null
            pendingReinstallJobLogId = null
            toast("请先在设置里允许本应用安装未知应用，再点一次「卸载重装」")
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
            return
        }
        toast("旧应用已卸载，正在安装新版本…")
        launchInstall(apk, plan.packageName, pendingReinstallJobLogId) { ok, detail ->
            onReinstallInstallResult(ok, detail)
        }
    }

    /** The (single) reinstall's install finished (session callback or
     * ACTION_VIEW fallback). */
    private fun onReinstallInstallResult(success: Boolean, detail: String) {
        val plan = pendingReinstallPlan
        pendingReinstallPlan = null
        pendingReinstallApk = null
        pendingReinstallJobLogId = null
        if (plan == null) return
        if (success) {
            toast("已卸载重装：${plan.packageName}")
        } else {
            toast("新版本安装未完成，旧应用已卸载")
        }
        refresh()
    }

    private fun enqueueUpdate(update: com.lingguang.toolkit.core.library.UpdateAll.UpdatePlan) {
        // v1.13.0: pre-extraction gate — a PACKAGE job publishes to
        // the chosen output folder; prompt for the grant FIRST.
        AllFilesGate.ensure(this) {
            BatchService.enqueue(
                this,
                JobQueue.JobSpec(
                    label = "${update.packageName} 更新",
                    kind = JobQueue.Kind.PACKAGE,
                    input = update.bundleDirPath,
                    presetName = AppSettings.getPresetName(this),
                    packageNameOverride = update.packageName,
                    versionCodeOverride = update.resolvedVersionCode,
                ),
            )
            toast("已加入更新队列：${update.packageName} → versionCode ${update.resolvedVersionCode}")
        }
    }

    /**
     * v1.5.0: [更新全部并安装] — packages every due update (same
     * UpdateAll.plan as the list), then chains the install intents
     * one after another. The packaging runs in the BatchService queue
     * as before; [onQueueChanged] starts the chain once every update
     * job is terminal, so the installs never start before the APKs
     * exist.
     * v1.7.0: also covers cert-mismatch apps — their reinstall plans
     * (ReinstallPlan.planAll, same inputs) are packaged in the same
     * queue, then chained uninstall → install PER APP (one app fully
     * done before the next starts). Installs go through
     * PackageInstaller sessions (launchInstall), not ACTION_VIEW.
     * v1.14.0: no Claude slot for "更新全部" (§10-15) — kept in code,
     * no UI entry.
     */
    private fun updateAllAndInstall() {
        if (pendingUpdateJobs.isNotEmpty() || pendingReinstallAllJobs.isNotEmpty()) {
            toast("更新打包正在进行，完成后会自动开始安装")
            return
        }
        // v1.7.0: a single reinstall in flight owns the shared
        // uninstall launcher — don't start the batch under it.
        if (pendingReinstallJobId != null || reinstallAllActive) {
            toast("正在准备单个卸载重装，请稍等")
            return
        }
        val plan = computeUpdatePlan()
        val reinstallPlan = computeReinstallPlan()
        if (plan.updates.isEmpty() && reinstallPlan.plans.isEmpty()) {
            toast("没有可更新的应用")
            return
        }
        // v1.13.0: pre-extraction gate — the whole batch packages
        // to the chosen output folder; prompt for the grant FIRST
        // instead of letting every job fail at publish time.
        AllFilesGate.ensure(this) {
            pendingUpdatePlan = plan
            pendingReinstallAllPlan = reinstallPlan
            val jobIds = HashMap<String, String>()
            pendingUpdateJobs = plan.updates.map { update ->
                val rec = BatchService.enqueue(
                    this,
                    JobQueue.JobSpec(
                        label = "${update.packageName} 更新",
                        kind = JobQueue.Kind.PACKAGE,
                        input = update.bundleDirPath,
                        presetName = AppSettings.getPresetName(this),
                        packageNameOverride = update.packageName,
                        versionCodeOverride = update.resolvedVersionCode,
                    ),
                )
                jobIds[update.packageName] = rec.id
                rec.id to update.packageName
            }
            pendingReinstallAllJobs = reinstallPlan.plans.map { reinstall ->
                val rec = BatchService.enqueue(
                    this,
                    JobQueue.JobSpec(
                        label = "${reinstall.packageName} 卸载重装",
                        kind = JobQueue.Kind.PACKAGE,
                        input = reinstall.bundleDirPath,
                        presetName = AppSettings.getPresetName(this),
                        packageNameOverride = reinstall.packageName,
                        versionCodeOverride = reinstall.resolvedVersionCode,
                    ),
                )
                jobIds[reinstall.packageName] = rec.id
                rec.id to reinstall.packageName
            }
            installJobIds = jobIds
            val total = plan.updates.size + reinstallPlan.plans.size
            toast("已加入更新队列：$total 个应用，打包完成后依次安装")
        }
    }

    /** Queue listener: when every pending update job is terminal, build
     * the install chain (core ChainedInstall.plan) and start it. */
    private fun onQueueChanged() {
        // v1.6.0: the reinstall chain is driven by the same listener.
        onReinstallJobChanged()
        // v1.7.0: the batch reinstall-all chain, same listener.
        onReinstallAllJobsChanged()
        val jobs = pendingUpdateJobs
        if (jobs.isEmpty()) return
        val states = jobs.map { BatchService.queue.find(it.first)?.state }
        // A job whose record is gone (null) counts as terminal with no
        // APK — ChainedInstall.plan skips it with a reason instead of
        // stalling the chain forever.
        if (states.any { it == JobQueue.State.QUEUED || it == JobQueue.State.RUNNING || it == JobQueue.State.PAUSED }) {
            return
        }
        val plan = pendingUpdatePlan
        pendingUpdateJobs = emptyList()
        pendingUpdatePlan = null
        if (plan == null) return
        val apks = jobs.mapNotNull { (jobId, pkg) ->
            val path = BatchService.queue.find(jobId)?.outputPath?.takeIf { it.isNotBlank() }
            if (path != null) pkg to path else null
        }.toMap()
        startInstallChain(ChainedInstall.plan(plan.updates, apks))
    }

    /** v1.7.0: when every batch-reinstall packaging job is terminal,
     * build the uninstall → install chain (core ReinstallPlan.chain)
     * and start it — one app fully done before the next starts. */
    private fun onReinstallAllJobsChanged() {
        val jobs = pendingReinstallAllJobs
        if (jobs.isEmpty()) return
        val states = jobs.map { BatchService.queue.find(it.first)?.state }
        if (states.any { it == JobQueue.State.QUEUED || it == JobQueue.State.RUNNING || it == JobQueue.State.PAUSED }) {
            return
        }
        val allResult = pendingReinstallAllPlan
        pendingReinstallAllJobs = emptyList()
        pendingReinstallAllPlan = null
        if (allResult == null) return
        val apks = jobs.mapNotNull { (jobId, pkg) ->
            val path = BatchService.queue.find(jobId)?.outputPath?.takeIf { it.isNotBlank() }
            if (path != null) pkg to path else null
        }.toMap()
        startReinstallChain(ReinstallPlan.chain(allResult.plans, apks))
    }

    /**
     * v1.7.0: start the batch reinstall chain. The data-loss warning
     * comes FIRST, once, listing every app about to be uninstalled
     * ("卸载会清除这些应用的数据，无法恢复") — no uninstall runs
     * before the user confirms it.
     */
    private fun startReinstallChain(chain: ReinstallPlan.ChainPlan) {
        reinstallSteps = chain.steps
        reinstallSkipped = chain.skipped
        reinstallIndex = 0
        reinstallResults.clear()
        reinstallAllActive = false
        currentReinstallStepApk = null
        if (chain.steps.isEmpty()) {
            finishReinstallChain()
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            for (step in chain.steps) {
                reinstallResults.add("${step.packageName}：未允许安装未知应用")
            }
            reinstallIndex = chain.steps.size
            toast("请先在设置里允许本应用安装未知应用，再点一次「更新全部并安装」")
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
            finishReinstallChain()
            return
        }
        val names = chain.steps.joinToString("\n") {
            "· ${it.packageName}（versionCode ${it.resolvedVersionCode}）"
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("卸载重装 ${chain.steps.size} 个应用")
            .setMessage(
                "卸载会清除这些应用的数据，无法恢复。\n\n$names\n\n" +
                "每个应用都是：先打包好新 APK，再卸载旧应用，再安装新 APK，" +
                "一个做完再做下一个。确定继续吗？",
            )
            .setPositiveButton("卸载重装") { _, _ ->
                reinstallAllActive = true
                toast("正在卸载重装 1/${chain.steps.size}：${chain.steps[0].packageName}")
                reinstallNext()
            }
            .setNegativeButton("取消") { _, _ ->
                for (step in chain.steps) {
                    reinstallResults.add("${step.packageName}：已取消（旧应用未动）")
                }
                reinstallIndex = chain.steps.size
                finishReinstallChain()
            }
            .show()
    }

    /** Next app in the batch reinstall chain (uninstall first). */
    private fun reinstallNext() {
        if (reinstallIndex >= reinstallSteps.size) {
            finishReinstallChain()
            return
        }
        val step = reinstallSteps[reinstallIndex]
        val staged = stageApkForInstall(step.apkPath)
        if (staged == null) {
            logToJob(installJobIds[step.packageName], "${step.packageName}：找不到打包好的 APK（${step.apkPath}），旧应用未动")
            reinstallResults.add("${step.packageName}：找不到打包好的 APK（${step.apkPath}），旧应用未动")
            reinstallIndex++
            reinstallNext()
            return
        }
        currentReinstallStepApk = staged
        toast("正在卸载重装 ${reinstallIndex + 1}/${reinstallSteps.size}：${step.packageName}")
        val intent = Intent(Intent.ACTION_DELETE).apply {
            data = Uri.parse("package:${step.packageName}")
        }
        uninstallLauncher.launch(intent)
    }

    /** End summary for the batch reinstall chain: installed / failed /
     * skipped (packaging produced no APK) — failures are reported
     * with their exact cause, never silently skipped. */
    private fun finishReinstallChain() {
        reinstallAllActive = false
        currentReinstallStepApk = null
        val installed = reinstallResults.count { it.endsWith("已安装") || it.contains("已安装（") }
        val failed = reinstallResults.filter { !it.endsWith("已安装") && !it.contains("已安装（") }
        val summary = buildString {
            append("卸载重装完成：${reinstallResults.size} 个里 $installed 个已安装")
            if (failed.isNotEmpty()) {
                append("，${failed.size} 个失败：\n")
                append(failed.joinToString("\n"))
            }
            if (reinstallSkipped.isNotEmpty()) {
                append("\n${reinstallSkipped.size} 个未重装（打包未产出 APK，旧应用未动）：\n")
                append(reinstallSkipped.joinToString("\n") { "${it.packageName}：${it.reason}" })
            }
        }
        toast(summary.lines().first())
        refresh()
    }

    /** Start the install chain (or report immediately when there is
     * nothing to install — every skip is named in the summary). */
    private fun startInstallChain(chain: ChainedInstall.Plan) {
        installSteps = chain.steps
        installSkipped = chain.skipped
        installIndex = 0
        installResults.clear()
        if (chain.steps.isEmpty()) {
            finishInstallChain()
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            for (step in chain.steps) {
                installResults.add("${step.packageName}：未允许安装未知应用")
            }
            installIndex = chain.steps.size
            toast("请先在设置里允许本应用安装未知应用，再点一次「更新全部并安装」")
            val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
            finishInstallChain()
            return
        }
        toast("正在安装更新 1/${chain.steps.size}：${chain.steps[0].packageName}")
        installNext()
    }

    private fun installNext() {
        if (installIndex >= installSteps.size) {
            finishInstallChain()
            return
        }
        val step = installSteps[installIndex]
        val staged = stageApkForInstall(step.apkPath)
        if (staged == null) {
            logToJob(installJobIds[step.packageName], "${step.packageName}：找不到打包好的 APK（${step.apkPath}）")
            installResults.add("${step.packageName}：找不到打包好的 APK（${step.apkPath}）")
            installIndex++
            installNext()
            return
        }
        toast("正在安装更新 ${installIndex + 1}/${installSteps.size}：${step.packageName}")
        // v1.7.0: PackageInstaller sessions (definitive result) with
        // ACTION_VIEW as the fallback when sessions are unavailable.
        launchInstall(staged, step.packageName, installJobIds[step.packageName]) { _, detail ->
            installResults.add(detail)
            installIndex++
            installNext()
        }
    }

    /**
     * v1.7.0: install one APK through a PackageInstaller session
     * (SessionInstaller) and report the DEFINITIVE result via
     * [onDone] (success + one detail line for the summary and the
     * per-job log). When sessions are unavailable on this device,
     * the exact cause is logged and the old ACTION_VIEW intent runs
     * instead — its resultCode is unreliable, so the fallback detail
     * says so explicitly. A session whose callback never arrives is
     * treated as abandoned after 120 s so the chain never stalls.
     */
    private fun launchInstall(
        apk: File,
        packageName: String,
        jobId: String?,
        onDone: (Boolean, String) -> Unit,
    ) {
        when (val outcome = SessionInstaller.install(this, apk, packageName)) {
            is SessionInstaller.Outcome.Committed -> {
                val sessionId = outcome.sessionId
                logToJob(jobId, "$packageName：安装会话已提交（session $sessionId），等待系统安装结果…")
                var done = false
                val finishOnce: (Boolean, String) -> Unit = { ok, detail ->
                    if (!done) {
                        done = true
                        sessionCallbacks.remove(sessionId)
                        onDone(ok, detail)
                    }
                }
                sessionCallbacks[sessionId] = { result ->
                    logToJob(jobId, result.describe())
                    finishOnce(result.success, result.describe())
                }
                Handler(Looper.getMainLooper()).postDelayed({
                    // v1.10.0 hardening: the activity may be gone by
                    // the time the watchdog fires (rotation / back) —
                    // never run the install chain on a destroyed
                    // activity (installLauncher.launch would throw).
                    // The receiver is unregistered in onDestroy, so a
                    // live callback can only arrive while alive; the
                    // watchdog just drops silently when dead.
                    // (v1.11.0: the guard is InstallWatchdog, a pure
                    // function, so the JVM test can prove it — the
                    // inline `isDestroyed || isFinishing` was
                    // untestable.)
                    if (!InstallWatchdog.shouldProceed(isDestroyed, isFinishing)) return@postDelayed
                    if (sessionCallbacks.containsKey(sessionId)) {
                        val abandoned = SessionInstaller.abandonedResult(sessionId, packageName)
                        logToJob(jobId, abandoned.describe())
                        finishOnce(false, abandoned.describe())
                    }
                }, 120_000)
            }
            is SessionInstaller.Outcome.FallbackNeeded -> {
                logToJob(jobId, "$packageName：PackageInstaller 会话不可用（${outcome.cause}），改用安装器打开")
                val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", apk)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                fallbackAfterInstall = { resultCode ->
                    val ok = resultCode == RESULT_OK
                    val detail = if (ok) {
                        "$packageName：已安装（经安装器打开返回成功；注意 ACTION_VIEW 的返回值不可靠，请在已安装列表里确认）"
                    } else {
                        "$packageName：安装未完成（安装器返回 resultCode=$resultCode；ACTION_VIEW 的返回值不可靠，请在已安装列表里确认是否已安装）"
                    }
                    logToJob(jobId, detail)
                    onDone(ok, detail)
                }
                installLauncher.launch(intent)
            }
        }
    }

    /** v1.7.0: append one line to a packaging job's per-job log
     * (JobLogStore) — install outcomes carry the exact session
     * status/reason instead of a generic message. No-op without a job id. */
    private fun logToJob(jobId: String?, line: String) {
        if (jobId.isNullOrBlank()) return
        JobLogStore.append(this, jobId, line)
    }

    /** One ACTION_VIEW fallback install returned — run its stored
     * continuation (the session path never comes through here).
     * v1.7.0: the old "安装未完成（resultCode=N）" reading is kept
     * only inside the fallback detail, which explicitly says the
     * resultCode is unreliable. */
    private fun onInstallResult(resultCode: Int) {
        val cont = fallbackAfterInstall ?: return
        fallbackAfterInstall = null
        cont(resultCode)
    }

    /** End summary: installed / failed / skipped (packaging produced
     * no APK) — failures are reported, never silently skipped.
     * v1.7.0: install details now carry the exact PackageInstaller
     * status ("已安装（PackageInstaller STATUS_SUCCESS）"), so the
     * count matches on that too, not just the bare "已安装". */
    private fun finishInstallChain() {
        val installed = installResults.count { it.endsWith("已安装") || it.contains("已安装（") }
        val failed = installResults.filter { !it.endsWith("已安装") && !it.contains("已安装（") }
        val summary = buildString {
            append("更新安装完成：${installResults.size} 个里 $installed 个已安装")
            if (failed.isNotEmpty()) {
                append("，${failed.size} 个失败：\n")
                append(failed.joinToString("\n"))
            }
            if (installSkipped.isNotEmpty()) {
                append("\n${installSkipped.size} 个未安装（打包未产出 APK）：\n")
                append(installSkipped.joinToString("\n") { "${it.packageName}：${it.reason}" })
            }
        }
        toast(summary.lines().first())
        refresh()
    }

    /**
     * Stage a packaged APK into cacheDir for the install intent:
     * outputPath is a file path (private/Downloads output) or a SAF
     * content URI — either way the installer gets a FileProvider URI
     * under cache-path, which file_paths.xml covers.
     */
    private fun stageApkForInstall(apkPath: String): File? = runCatching {
        val staged = File(cacheDir, "update-install-${System.currentTimeMillis()}.apk")
        if (apkPath.startsWith("content://")) {
            contentResolver.openInputStream(Uri.parse(apkPath))?.use { input ->
                staged.outputStream().use { input.copyTo(it) }
            } ?: return null
        } else {
            File(apkPath).inputStream().use { input ->
                staged.outputStream().use { input.copyTo(it) }
            }
        }
        staged.takeIf { it.isFile && it.length() > 0 }
    }.getOrNull()

    private fun outputDirForStats(): File =
        OutputDirs.fileOutputDir(this) ?: File(filesDir, "output")

    /** v1.9.0: one-line verification summary for the row. */
    private fun verificationSummary(
        report: com.lingguang.toolkit.core.apk.ApkVerifier.Report,
    ): String {
        val parts = report.checks.joinToString("；") {
            "${it.name}${if (it.passed) "通过" else "失败"}"
        }
        val failed = report.checks.firstOrNull { !it.passed }
        return "验证：${if (report.ok) "通过" else "未通过"}（$parts）" +
            if (failed != null) "\n${failed.detail}" else ""
    }

    /** v1.9.0: share one APK's verification report as text. */
    private fun shareVerification(out: OutputDirs.OutputFile, verifyKey: String) {
        val report = apkVerificationResults[verifyKey] ?: run {
            toast("还没有验证结果，先点「验证」")
            return
        }
        val file = File(cacheDir, "apk-verify-${out.name}.txt")
        file.writeText(report.formatText(), Charsets.UTF_8)
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "分享验证结果 ${out.name}"))
    }

    // ---------------------------------------------------------------- actions

    /** Bundle "打开" (v1.2.0): back to MainActivity with the bundle
     * selected (EXTRA_OPEN_BUNDLE). No Claude slot in v1.14.0 —
     * kept in code, no UI entry (§10-16). */
    private fun openBundle(dir: File) {
        val intent = Intent(this, MainActivity::class.java)
        intent.putExtra(MainActivity.EXTRA_OPEN_BUNDLE, dir.absolutePath)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
    }

    private fun openOutput(out: OutputDirs.OutputFile) {
        if (out.name.endsWith(".apk")) {
            val uri = out.file?.let { FileProvider.getUriForFile(this, "$packageName.fileprovider", it) } ?: out.uri
                ?: return
            if (!packageManager.canRequestPackageInstalls()) {
                toast("请先在设置里允许本应用安装未知应用")
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
                intent.data = android.net.Uri.parse("package:$packageName")
                startActivity(intent)
                return
            }
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } else {
            shareOutput(out)
        }
    }

    private fun shareOutput(out: OutputDirs.OutputFile) {
        val uri = out.file?.let { FileProvider.getUriForFile(this, "$packageName.fileprovider", it) } ?: out.uri
            ?: return
        val mime = if (out.name.endsWith(".apk")) "application/vnd.android.package-archive" else "application/zip"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "分享 ${out.name}"))
    }

    private fun shareBundleZip(dir: File) {
        toast("正在导出 ZIP…")
        executor.execute {
            try {
                val staged = File(cacheDir, "${dir.name}_源码.zip")
                com.lingguang.toolkit.core.extract.ZipExport.exportBundle(dir, staged) {}
                runOnUiThread {
                    val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", staged)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(intent, "分享 ZIP 源码"))
                }
            } catch (e: Exception) {
                runOnUiThread { toast("导出失败：${e.message}") }
            }
        }
    }

    private fun importZip(uri: Uri) {
        toast("正在导入 ZIP…")
        executor.execute {
            try {
                val staged = File(cacheDir, "import.zip")
                contentResolver.openInputStream(uri)?.use { it.copyTo(staged.outputStream()) }
                    ?: throw IllegalStateException("无法读取 ZIP")
                val name = DocumentFile.fromSingleUri(this, uri)?.name
                    ?.removeSuffix(".zip") ?: "导入应用"
                val segment = PackageNaming.deriveSegment(name) ?: "app"
                val dir = BundleLibrary.versionedBundleDir(File(filesDir, "bundles"), segment, "1")
                dir.mkdirs()
                ZipInputStream(staged.inputStream().buffered()).use { zin ->
                    var entry: ZipEntry?
                    while (zin.nextEntry.also { entry = it } != null) {
                        val e = entry!!
                        if (e.isDirectory) continue
                        val dest = File(dir, e.name)
                        if (!dest.canonicalPath.startsWith(dir.canonicalPath)) continue
                        dest.parentFile?.mkdirs()
                        dest.outputStream().use { zin.copyTo(it) }
                    }
                }
                ensureMeta(dir, name)
                runOnUiThread {
                    toast("已导入：${dir.name}")
                    refresh()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("导入失败：${e.message}") }
            }
        }
    }

    private fun importFolder(uri: Uri) {
        toast("正在导入文件夹…")
        executor.execute {
            try {
                val tree = DocumentFile.fromTreeUri(this, uri)
                    ?: throw IllegalStateException("无法打开文件夹")
                val name = tree.name ?: "导入应用"
                val segment = PackageNaming.deriveSegment(name) ?: "app"
                val dir = BundleLibrary.versionedBundleDir(File(filesDir, "bundles"), segment, "1")
                dir.mkdirs()
                fun copy(doc: DocumentFile, dest: File) {
                    if (doc.isDirectory) {
                        dest.mkdirs()
                        doc.listFiles().forEach { copy(it, File(dest, it.name ?: "file")) }
                    } else if (doc.isFile) {
                        contentResolver.openInputStream(doc.uri)?.use { input ->
                            dest.outputStream().use { input.copyTo(it) }
                        }
                    }
                }
                copy(tree, dir)
                ensureMeta(dir, name)
                runOnUiThread {
                    toast("已导入：${dir.name}")
                    refresh()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("导入失败：${e.message}") }
            }
        }
    }

    /** Imported bundles have no _meta.json — write a minimal one so they can be packaged. */
    private fun ensureMeta(dir: File, appName: String) {
        val metaFile = File(dir, "_meta.json")
        if (metaFile.isFile) return
        val meta = buildJsonObject {
            put("share_url", "")
            put("shareId", "")
            put("appName", appName)
            put("version", "1")
            put("structure", if (File(dir, "base.js").exists()) "standard" else "standard")
        }
        metaFile.writeText(Json.encodeToString(JsonObject.serializer(), meta), Charsets.UTF_8)
    }

    /** v1.3.0: the installed app's signing cert vs the toolkit's own
     * on-device key. A mismatch means Android will refuse the update
     * (INSTALL_FAILED_UPDATE_INCOMPATIBLE) — the user must uninstall
     * first. True = mismatch, false = same key (or not checkable). */
    private fun installedCertMismatch(pkg: String): Boolean {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            }
        }.getOrNull() ?: return false
        val installedCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.map { it.toByteArray() }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.map { it.toByteArray() }
        } ?: return false
        val ownCert = runCatching {
            Signing.loadOrCreateKeystore(
                File(filesDir, "keystore.p12"),
                "lingguang-toolkit".toCharArray(),
            ).certificates.firstOrNull()?.encoded
        }.getOrNull() ?: return false
        val ownSha = sha256Hex(ownCert)
        return installedCerts.none { sha256Hex(it) == ownSha }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** v1.3.0: full-set local backup (same ZIP Drive sync uploads) —
     * bundles + profiles + presets + history + followed authors +
     * settings, with a manifest. The old ad-hoc version only backed
     * up bundles/ + profiles/. */
    private fun backup() {
        toast("正在备份…")
        executor.execute {
            try {
                val staged = File(cacheDir, "灵光打包_备份.zip")
                DriveBackup.buildBackup(
                    filesDir, DriveSyncActivity.collectExtras(this),
                    staged, BuildConfig.VERSION_NAME,
                )
                val published = OutputDirs.publish(this, staged, staged.name)
                runOnUiThread {
                    toast("备份已保存：${published.file?.name ?: published.uri}")
                    refresh()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("备份失败：${e.message}") }
            }
        }
    }

    private fun restoreBackup(uri: Uri) {
        toast("正在恢复备份…")
        executor.execute {
            try {
                val staged = File(cacheDir, "restore.zip")
                contentResolver.openInputStream(uri)?.use { it.copyTo(staged.outputStream()) }
                    ?: throw IllegalStateException("无法读取备份")
                val report = DriveBackup.restoreBackup(staged, filesDir) { name, bytes ->
                    DriveSyncActivity.restoreExtras(this, name, bytes)
                }
                runOnUiThread {
                    toast(
                        "恢复完成：${report.restoredFiles} 个文件，${report.restoredExtras.size} 项设置" +
                            if (report.skipped.isNotEmpty()) "（跳过 ${report.skipped.size} 项）" else "",
                    )
                    refresh()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("恢复失败：${e.message}") }
            }
        }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}

/**
 * v1.11.0: the 120 s install-chain watchdog's liveness guard as a
 * pure function, so the JVM test can prove it. The v1.10.0 fix
 * (return early when the activity is destroyed/finishing) lived
 * inline in the Handler lambda, which no JVM test could reach —
 * the guard is exactly `!isDestroyed && !isFinishing`, and a
 * future edit that drops half of it fails InstallWatchdogTest.
 */
internal object InstallWatchdog {
    fun shouldProceed(isDestroyed: Boolean, isFinishing: Boolean): Boolean =
        !isDestroyed && !isFinishing
}
