package com.lingguang.toolkit

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.IntegrityCheck
import com.lingguang.toolkit.core.apk.Signing
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.LinkCleaner
import com.lingguang.toolkit.core.extract.MetaJson
import com.lingguang.toolkit.core.extract.PackageNaming
import com.lingguang.toolkit.core.extract.ProfileExport
import com.lingguang.toolkit.core.extract.ShareMeta
import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.library.BundleLibrary
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Foreground batch service (v1.2.0): the real batch queue. Jobs keep
 * running with the screen off — a foreground service with a progress
 * notification (and a cancel action) — because the work is
 * user-initiated and visible, not a deferred background sync (that is
 * why a foreground service was chosen over WorkManager: the user
 * watches the queue, pauses/resumes/cancels it, and the queue must
 * drain now, not on the system's schedule; the trade-off is that a
 * killed process loses the queued jobs, which the README states).
 *
 * Parallelism (JobQueue policy): up to 2 extract jobs run at once
 * (each internally parallelises downloads at the user's concurrency
 * setting); package jobs are serialised on one thread. Pause/resume/
 * cancel are honoured at phase boundaries (after queryShareInfo,
 * between apps of a profile job, before signing).
 */
class BatchService : Service() {

    companion object {
        const val ACTION_ENQUEUE = "com.lingguang.toolkit.ENQUEUE"
        const val ACTION_CANCEL_JOB = "com.lingguang.toolkit.CANCEL_JOB"
        const val ACTION_CANCEL_ALL = "com.lingguang.toolkit.CANCEL_ALL"
        const val EXTRA_LABEL = "label"
        const val EXTRA_KIND = "kind"
        const val EXTRA_INPUT = "input"
        const val EXTRA_PRESET = "preset"
        const val EXTRA_JOB_ID = "job_id"

        private const val CHANNEL_ID = "batch"
        private const val NOTIF_ID = 1001

        /** The single shared queue (the UI and the service see the same one). */
        val queue = JobQueue()

        /** UI refresh listeners (MainActivity / ProfileActivity). */
        private val listeners = mutableSetOf<() -> Unit>()

        fun addListener(l: () -> Unit) = listeners.add(l)
        fun removeListener(l: () -> Unit) = listeners.remove(l)
        fun notifyListeners() = listeners.toList().forEach { runCatching { it() } }

        fun enqueue(context: Context, spec: JobQueue.JobSpec): JobQueue.JobRecord {
            val rec = queue.enqueue(spec)
            start(context)
            return rec
        }

        fun start(context: Context) {
            val intent = Intent(context, BatchService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelJob(context: Context, jobId: String) {
            val intent = Intent(context, BatchService::class.java)
            intent.action = ACTION_CANCEL_JOB
            intent.putExtra(EXTRA_JOB_ID, jobId)
            context.startService(intent)
        }

        fun cancelAll(context: Context) {
            val intent = Intent(context, BatchService::class.java)
            intent.action = ACTION_CANCEL_ALL
            context.startService(intent)
        }
    }

    private val extractPool = Executors.newFixedThreadPool(2)
    private val packagePool = Executors.newSingleThreadExecutor()
    private val running = Collections.synchronizedList(ArrayList<Future<*>>())
    @Volatile private var dispatcherRunning = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "批量任务",
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = "提取/打包批量任务进度" }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_JOB -> {
                queue.cancel(intent.getStringExtra(EXTRA_JOB_ID) ?: return START_NOT_STICKY)
                notifyListeners()
            }
            ACTION_CANCEL_ALL -> {
                queue.all().forEach { queue.cancel(it.id) }
                queue.resumeAll()
                notifyListeners()
            }
        }
        startForeground(NOTIF_ID, buildNotification("批量任务运行中", "等待任务…"))
        if (!dispatcherRunning) {
            dispatcherRunning = true
            Thread(::dispatchLoop, "batch-dispatcher").start()
        }
        return START_STICKY
    }

    private fun buildNotification(title: String, text: String): Notification {
        val mainIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val cancelIntent = PendingIntent.getService(
            this, 1,
            Intent(this, BatchService::class.java).apply { action = ACTION_CANCEL_ALL },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(mainIntent)
            .addAction(0, "取消全部", cancelIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.notify(NOTIF_ID, buildNotification("批量任务运行中", text))
    }

    private fun dispatchLoop() {
        try {
            while (true) {
                running.removeAll { it.isDone }
                val next = queue.nextToRun()
                if (next != null) {
                    queue.markRunning(next.id, System.currentTimeMillis())
                    val pool = if (next.spec.kind == JobQueue.Kind.PACKAGE) packagePool else extractPool
                    running.add(pool.submit { runJob(next) })
                    notifyListeners()
                } else if (running.isEmpty() && !queue.hasActive()) {
                    break
                }
                Thread.sleep(300)
            }
        } finally {
            dispatcherRunning = false
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    /** Wait while this job (or the whole queue) is paused; false = cancelled. */
    private fun waitIfPaused(job: JobQueue.JobRecord): Boolean {
        while (queue.isPaused(job.id)) {
            if (queue.isCancelled(job.id)) return false
            Thread.sleep(400)
        }
        return !queue.isCancelled(job.id)
    }

    private fun log(job: JobQueue.JobRecord, line: String) {
        JobLogStore.append(this, job.id, line)
        queue.updateProgress(job.id, line)
        updateNotification("${job.spec.label}：$line")
        notifyListeners()
    }

    private fun runJob(job: JobQueue.JobRecord) {
        try {
            when (job.spec.kind) {
                JobQueue.Kind.EXTRACT -> runExtract(job)
                JobQueue.Kind.PACKAGE -> runPackage(job)
                JobQueue.Kind.EXTRACT_AND_PACKAGE -> {
                    if (LinkCleaner.clean(job.spec.input).isProfile) {
                        // Profile link: extract-all, then package-all.
                        runProfileExtract(job)
                        if (!waitIfPaused(job)) return
                        runProfilePackage(job)
                    } else {
                        val dir = runExtract(job, finish = false) ?: return
                        if (!waitIfPaused(job)) return
                        val (apk, line) = runPackageOnDir(job, dir)
                        queue.markDone(job.id, System.currentTimeMillis(),
                            outputBytes = apk.length(), detail = line)
                    }
                }
                JobQueue.Kind.PROFILE_EXTRACT -> runProfileExtract(job)
                JobQueue.Kind.PROFILE_PACKAGE -> runProfilePackage(job)
            }
        } catch (e: InterruptedException) {
            queue.markFailed(job.id, System.currentTimeMillis(), "已取消")
        } catch (e: Exception) {
            if (queue.isCancelled(job.id)) {
                queue.cancel(job.id)
            } else {
                // v1.7.0: the exact failure WITH its cause (exception
                // class + message) in both the job record and the
                // per-job log — a bare e.message ("null") is not
                // diagnosable on the phone.
                val cause = "${e.javaClass.simpleName}: ${e.message ?: "未知错误"}"
                queue.markFailed(job.id, System.currentTimeMillis(), cause)
                log(job, "失败：$cause")
            }
        } finally {
            // v1.6.0: proactive update prompt — a newly packaged bundle
            // for an already-installed app posts "N 个应用可更新"
            // (in-app badge only when notifications are denied).
            if (queue.find(job.id)?.state == JobQueue.State.DONE &&
                (job.spec.kind == JobQueue.Kind.PACKAGE ||
                    job.spec.kind == JobQueue.Kind.EXTRACT_AND_PACKAGE)
            ) {
                runCatching {
                    packageNameForCompletedJob(job)?.let { pkg ->
                        UpdatePromptNotifier.notifyIfInstalled(this, listOf(pkg))
                    }
                }
            }
            notifyListeners()
        }
    }

    /** The package name a completed packaging job produced (override
     * when the job carried one, else preset prefix + bundle segment). */
    private fun packageNameForCompletedJob(job: JobQueue.JobRecord): String? {
        job.spec.packageNameOverride?.let { return it }
        val dirPath = queue.find(job.id)?.bundleDir?.takeIf { it.isNotBlank() } ?: return null
        val meta = MetaJson.read(File(dirPath)) ?: return null
        val segment = PackageNaming.deriveSegment(meta.appName) ?: return null
        return "${PresetStore.active(this).packagePrefix}.$segment"
    }

    private fun extractor(job: JobQueue.JobRecord): Extractor {
        val threads = AppSettings.getConcurrency(this)
        return Extractor(
            client = Extractor.defaultClient(threads),
            progress = { msg -> JobLogStore.append(this, job.id, msg) },
        )
    }

    private fun bundlesDir(): File = File(filesDir, "bundles").also { it.mkdirs() }

    /** Extract one link; returns the bundle dir, or null on failure/cancel.
     * With [finish] false the job is NOT marked DONE — the caller (the
     * combined extract+package flow) finishes it after packaging. */
    private fun runExtract(job: JobQueue.JobRecord, finish: Boolean = true): File? {
        val ex = extractor(job)
        val clean = LinkCleaner.clean(job.spec.input)
        if (clean.isProfile) {
            // A profile link enqueued as a single extract becomes a profile job.
            return runProfileExtract(job)
        }
        log(job, "查询应用信息…")
        val t0 = System.nanoTime()
        val meta = ex.queryShareInfo(clean.cleanUrl)
        log(job, "应用：${meta.appName} v${meta.version}（查询 ${(System.nanoTime() - t0) / 1_000_000}ms）")
        if (!waitIfPaused(job)) return null
        val segment = PackageNaming.deriveSegment(meta.appName) ?: "app"
        val outDir = BundleLibrary.versionedBundleDir(bundlesDir(), segment, meta.version)
        val result = ex.extract(meta, outDir, threads = AppSettings.getConcurrency(this))
        log(job, "提取完成：${result.fileCount} 个文件，${result.totalBytes / 1024} KB，" +
            "耗时 ${result.phaseMillis}，下载 ${result.downloaded} 个")
        HistoryStore.record(this, meta, outDir)
        queue.find(job.id)?.bundleDir = outDir.absolutePath
        if (finish) {
            queue.markDone(job.id, System.currentTimeMillis(),
                outputBytes = result.totalBytes,
                detail = "${meta.appName}：${result.fileCount} 个文件")
        }
        return outDir
    }

    private fun runProfileExtract(job: JobQueue.JobRecord): File? {
        val ex = extractor(job)
        val clean = LinkCleaner.clean(job.spec.input)
        log(job, "拉取作者主页…")
        val profile = ex.fetchProfile(clean.cleanUrl)
        log(job, "作者：${profile.nickName}，共 ${profile.apps.size} 个应用")
        // Full skill-parity export (apps.json + 清单 + csv + index + covers).
        val profileDir = File(File(filesDir, "profiles"), ProfileExport.sanitize(profile.nickName, "author"))
        val coverClient = okhttp3.OkHttpClient.Builder().build()
        val fetched = ProfileExport.exportAll(profile, profileDir) { url ->
            runCatching {
                val req = okhttp3.Request.Builder().url(url)
                    .header("User-Agent", Extractor.UA).build()
                coverClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.bytes() else null
                }
            }.getOrNull()
        }
        log(job, "主页清单已导出：${profileDir.name}/apps.json + 链接清单 + covers/")
        // Follow the author (new-app detection on the next visit).
        FollowedAuthorsStore.follow(
            this,
            FollowedAuthorsStore.Author(
                token = clean.id,
                nickName = profile.nickName,
                userId = profile.userId,
                avatar = profile.avatar,
                knownIds = ProfileExport.AuthorFollow.knownIds(fetched.apps),
                lastCheckMillis = System.currentTimeMillis(),
            ),
        )
        var done = 0
        var failed = 0
        var totalBytes = 0L
        for ((i, app) in fetched.apps.withIndex()) {
            if (!waitIfPaused(job)) return null
            log(job, "提取 ${i + 1}/${fetched.apps.size}：${app.appName}")
            try {
                val outDir = bundleDirFor(app.appName, app.version)
                val result = ex.extractFromProfileApp(app, outDir, threads = AppSettings.getConcurrency(this))
                HistoryStore.record(
                    this,
                    ShareMeta(
                        shareId = app.contentId ?: "", shareUrl = "",
                        shareTitle = app.title, contentId = app.contentId,
                        contentType = app.contentType, appName = app.appName,
                        packageUrl = app.packageUrl, version = app.version,
                        artifactId = app.artifactId, prompt = null,
                        summary = app.summary, appDesc = null,
                        mainScript = null, author = profile.nickName,
                        instanceId = app.instanceId,
                    ),
                    outDir,
                )
                done++
                totalBytes += result.totalBytes
            } catch (e: Exception) {
                failed++
                log(job, "提取失败（${app.appName}）：${e.message}")
            }
        }
        queue.markDone(job.id, System.currentTimeMillis(), outputBytes = totalBytes,
            detail = "作者 ${profile.nickName}：成功 $done 个，失败 $failed 个")
        return profileDir
    }

    private fun runProfilePackage(job: JobQueue.JobRecord) {
        // Input = profile token; package every bundle recorded for this
        // author's apps (matched by the follow store's known ids through
        // HistoryStore entries whose meta author matches, plus any bundle
        // whose _meta.json contentId is in the known set).
        val author = FollowedAuthorsStore.load(this)
            .firstOrNull { it.token == LinkCleaner.clean(job.spec.input).id }
        val known = author?.knownIds ?: emptySet()
        val dirs = BundleLibrary.scanBundles(bundlesDir())
            .map { it.dir }
            .filter { dir ->
                val meta = File(dir, "_meta.json")
                meta.isFile && known.any { meta.readText(Charsets.UTF_8).contains(it) }
            }
        if (dirs.isEmpty()) {
            queue.markFailed(job.id, System.currentTimeMillis(), "没有已提取的包可打包")
            return
        }
        var done = 0
        var failed = 0
        for (dir in dirs) {
            if (!waitIfPaused(job)) return
            try {
                runPackageOnDir(job, dir)
                done++
            } catch (e: Exception) {
                failed++
                log(job, "打包失败（${dir.name}）：${e.message}")
            }
        }
        queue.markDone(job.id, System.currentTimeMillis(),
            detail = "全部打包：成功 $done 个，失败 $failed 个")
    }

    private fun runPackage(job: JobQueue.JobRecord) {
        // Input = bundle dir absolute path.
        runPackageOnDir(job, File(job.spec.input))
    }

    /** Package one bundle; returns the staged APK and the integrity line.
     * Records the published path on the job (for the result card) and,
     * for a standalone PACKAGE job, marks the job DONE here. */
    private fun runPackageOnDir(job: JobQueue.JobRecord, bundleDir: File): Pair<File, String> {
        val meta = MetaJson.read(bundleDir)
            ?: throw IllegalStateException("bundle 缺少 _meta.json：${bundleDir.name}")
        val preset = PresetStore.load(this)
            .firstOrNull { it.name == job.spec.presetName }
            ?: PresetStore.active(this)
        val (derivedCode, _) = PackageNaming.versionFromMeta(meta.version)
        val segment = PackageNaming.deriveSegment(meta.appName) ?: "app"
        // v1.3.0: per-job overrides (update flow + Pro package-name
        // editing). The package name is RE-VALIDATED here — an invalid
        // override fails the job instead of silently packaging under a
        // different name. The versionCode override must be higher than
        // the derived one when the job is an update; the library only
        // ever enqueues a bumped value, and the service trusts the
        // override as given (it is the caller's responsibility).
        val overrideName = job.spec.packageNameOverride
        val packageName = if (overrideName != null) {
            val check = com.lingguang.toolkit.core.jobs.PackageNameValidator.validate(overrideName)
            if (!check.ok) throw IllegalArgumentException("包名不合法：${check.error}")
            overrideName
        } else {
            "${preset.packagePrefix}.$segment"
        }
        val versionCode = job.spec.versionCodeOverride ?: derivedCode
        val iconPng = when (preset.iconChoice) {
            "CUSTOM" -> AppSettings.getCustomIconUri(this)?.let { uri ->
                contentResolver.openInputStream(android.net.Uri.parse(uri))?.use { input ->
                    val bitmap = BitmapFactory.decodeStream(input)
                        ?: throw IllegalStateException("自定义图标无法解码")
                    IconUtil.makeLauncherIconPng(bitmap)
                }
            }
            "NONE" -> null
            else -> ApkPackager.findCover(bundleDir)?.let { IconUtil.makeLauncherIconPng(it) }
        }
        val template = copyTemplateAsset(preset.targetSdk, preset.orientation)
        val key = Signing.loadOrCreateKeystore(
            File(filesDir, "keystore.p12"),
            "lingguang-toolkit".toCharArray(),
        )
        val versionName = "1.0.$versionCode"
        val safeName = (meta.appName ?: "app").replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val staged = File(cacheDir, "pkgwork/${job.id}-${safeName}_${versionName}.apk")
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
        // On-device integrity check (badging + signature + zipalign, in-JVM).
        val integrity = IntegrityCheck.verify(staged)
        // v1.13.0: the `webapp.*` bridge warning rides on the job
        // record detail AND the per-job log — a bundle that calls
        // the old shell's bridge ships a broken game, and the warning
        // must never be silent.
        val webappWarning = result.webappScan.warningLine()
        val line = "打包完成：${staged.name}（${staged.length()} B，打包耗时 ${result.phaseMillis}）" +
            "｜校验：${integrity.summaryLine()}" +
            (webappWarning?.let { "\n$it" } ?: "")
        log(job, line)
        if (!integrity.ok) throw IllegalStateException("打包校验失败：${integrity.summaryLine()}")
        val published = OutputDirs.publish(this, staged, "${safeName}_${versionName}.apk")
        val where = published.file?.absolutePath ?: published.uri.toString()
        log(job, "已保存到：$where")
        queue.find(job.id)?.outputPath = where
        queue.find(job.id)?.bundleDir = bundleDir.absolutePath
        if (job.spec.kind == JobQueue.Kind.PACKAGE) {
            queue.markDone(job.id, System.currentTimeMillis(),
                outputBytes = staged.length(), detail = line)
        }
        return staged to line
    }

    private fun bundleDirFor(appName: String?, version: String?): File {
        val seg = PackageNaming.deriveSegment(appName) ?: "app"
        return BundleLibrary.versionedBundleDir(bundlesDir(), seg, version)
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
}

private object Collections {
    fun <T> synchronizedList(list: ArrayList<T>): MutableList<T> =
        java.util.Collections.synchronizedList(list)
}
