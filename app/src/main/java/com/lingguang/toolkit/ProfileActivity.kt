package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.LinkCleaner
import com.lingguang.toolkit.core.extract.ProfileApp
import com.lingguang.toolkit.core.extract.ProfileData
import com.lingguang.toolkit.core.extract.ProfileExport
import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.library.BundleLibrary
import java.io.File
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Dedicated author screen (v1.2.0) — the homepage feature is a
 * first-class screen, not a side card:
 *  - author header (avatar, name, fans/follow, app count)
 *  - full app list with covers, per-item extract + package state
 *  - 全部提取 / 全部打包 (through the foreground BatchService queue,
 *    with per-item progress and individual retry)
 *  - 导出主页包： one ZIP with apps.json + 链接清单 + covers/ +
 *    all extracted bundles (full skill parity)
 *  - 关注作者： saved authors; revisiting one re-fetches and
 *    highlights NEW apps since last time (contentId compare)
 *
 * Opened with EXTRA_LINK (profile link/token), or with no link to show
 * the followed-authors list.
 */
class ProfileActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_LINK = "link"
        const val EXTRA_TOKEN = "token"
    }

    private val executor = Executors.newSingleThreadExecutor()
    private var profile: ProfileData? = null
    private var token: String = ""
    private var adapter: ProfileAdapter? = null
    private val bundles = mutableMapOf<String, File>()

    private lateinit var tvHeader: TextView
    private lateinit var tvMeta: TextView
    private lateinit var ivAvatar: ImageView
    private lateinit var btnFollow: com.google.android.material.button.MaterialButton
    private lateinit var btnExtractAll: com.google.android.material.button.MaterialButton
    private lateinit var btnPackageAll: com.google.android.material.button.MaterialButton
    private lateinit var btnExport: com.google.android.material.button.MaterialButton
    private lateinit var rvApps: RecyclerView
    private lateinit var tvStatus: TextView

    private val queueListener = { refreshJobStates() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // v1.8.0: UiKit 2.0 — headline + label type, Material buttons,
        // toolbar with back (was: bare column, default gray buttons).
        val col = UiKit.column(this)
        val toolbar = com.google.android.material.appbar.MaterialToolbar(this).apply {
            title = "作者主页"
            setNavigationIcon(R.drawable.ic_back)
            setNavigationOnClickListener { finish() }
        }
        ivAvatar = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(120, 120)
        }
        tvHeader = UiKit.title(this, "")
        tvMeta = UiKit.label(this, "")
        btnFollow = UiKit.tonalButton(this, "关注作者") {}
        btnExtractAll = UiKit.filledButton(this, "全部提取") {}.apply { isEnabled = false }
        btnPackageAll = UiKit.filledButton(this, "全部打包") {}.apply { isEnabled = false }
        btnExport = UiKit.tonalButton(this, "导出主页包") {}.apply { isEnabled = false }
        tvStatus = UiKit.label(this, "")
        rvApps = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@ProfileActivity)
        }
        btnFollow.setOnClickListener { toggleFollow() }
        btnExtractAll.setOnClickListener { enqueueProfileJob(JobQueue.Kind.PROFILE_EXTRACT, "全部提取") }
        btnPackageAll.setOnClickListener { enqueueProfileJob(JobQueue.Kind.PROFILE_PACKAGE, "全部打包") }
        btnExport.setOnClickListener { exportProfileZip() }
        val scrollRoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            )
            addView(toolbar)
            val scroll = UiKit.scroll(this@ProfileActivity, col)
            scroll.layoutParams = LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                0, 1f,
            )
            addView(scroll)
        }
        col.addView(ivAvatar)
        col.addView(tvHeader)
        col.addView(tvMeta)
        col.addView(btnFollow)
        col.addView(btnExtractAll)
        col.addView(btnPackageAll)
        col.addView(btnExport)
        col.addView(tvStatus)
        col.addView(rvApps)
        setContentView(scrollRoot)

        BatchService.addListener(queueListener)
        val link = intent.getStringExtra(EXTRA_LINK)
        val tokenExtra = intent.getStringExtra(EXTRA_TOKEN)
        when {
            link != null -> loadProfile(link)
            tokenExtra != null -> loadFollowed(tokenExtra)
            else -> showFollowedList()
        }
    }

    override fun onDestroy() {
        BatchService.removeListener(queueListener)
        executor.shutdownNow()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- data

    private fun loadProfile(link: String) {
        tvStatus.text = "正在拉取作者主页…"
        executor.execute {
            try {
                val clean = LinkCleaner.clean(link)
                token = clean.id
                val data = Extractor(progress = {}).fetchProfile(clean.cleanUrl)
                runOnUiThread { showProfile(data, highlightNew = true) }
            } catch (e: Exception) {
                runOnUiThread { tvStatus.text = "拉取失败：${e.message}" }
            }
        }
    }

    private fun loadFollowed(tokenValue: String) {
        token = tokenValue
        loadProfile(tokenValue)
    }

    private fun showFollowedList() {
        tvHeader.text = "关注的作者"
        val authors = FollowedAuthorsStore.load(this)
        tvMeta.text = if (authors.isEmpty()) {
            "还没有关注的作者。粘贴一个作者主页链接来关注。"
        } else {
            "共 ${authors.size} 位作者，点一位重新拉取并查看新应用。"
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Reuse the screen below the status line for the author rows.
        rvApps.visibility = View.GONE
        for (author in authors) {
            val btn = UiKit.tonalButton(
                this,
                "${author.nickName ?: author.token}（上次 ${java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(author.lastCheckMillis))}）",
            ) {
                val intent = Intent(this@ProfileActivity, ProfileActivity::class.java)
                intent.putExtra(EXTRA_TOKEN, author.token)
                startActivity(intent)
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = 16 }
            }
            list.addView(btn)
        }
        (tvStatus.parent as LinearLayout).addView(list)
    }

    private fun showProfile(data: ProfileData, highlightNew: Boolean) {
        profile = data
        tvHeader.text = data.nickName ?: "灵光作者"
        tvMeta.text = buildString {
            data.fansCount?.let { append("粉丝 $it  ") }
            data.followCount?.let { append("关注 $it  ") }
            append("共 ${data.apps.size} 个应用")
        }
        CoverLoader.load(data.avatar, ivAvatar)
        btnFollow.text = if (FollowedAuthorsStore.isFollowed(this, token)) "已关注" else "关注作者"
        btnExtractAll.isEnabled = data.apps.isNotEmpty()
        btnPackageAll.isEnabled = data.apps.isNotEmpty()
        btnExport.isEnabled = true
        val previous = FollowedAuthorsStore.load(this).firstOrNull { it.token == token }
        val newIds = if (highlightNew && previous != null) {
            ProfileExport.AuthorFollow.newApps(previous.knownIds, data.apps)
                .mapNotNull { it.contentId }.toSet()
        } else emptySet()
        if (newIds.isNotEmpty()) {
            tvStatus.text = "有 ${newIds.size} 个新应用（🆕 标记）"
        } else {
            tvStatus.text = "共 ${data.apps.size} 个应用"
        }
        adapter = ProfileAdapter(
            data.apps,
            onExtract = { extractOne(it) },
            onSelect = { selectApp(it) },
        ).apply { this.newIds = newIds }
        rvApps.adapter = adapter
        rvApps.visibility = View.VISIBLE
        // Mark already-extracted apps DONE from the filesystem.
        for (app in data.apps) {
            val existing = BundleLibrary.findExisting(
                File(filesDir, "bundles"), app.appName, app.version, app.contentId,
            )
            if (existing != null) {
                bundles[app.contentId ?: "idx_${app.index}"] = existing
                adapter?.setState(app, ProfileAdapter.State.DONE)
            }
        }
        refreshJobStates()
    }

    // ---------------------------------------------------------------- actions

    private fun profileKey(app: ProfileApp): String = app.contentId ?: "idx_${app.index}"

    private fun extractOne(app: ProfileApp) {
        val adapter = adapter ?: return
        if (adapter.stateOf(app) == ProfileAdapter.State.EXTRACTING) return
        adapter.setState(app, ProfileAdapter.State.EXTRACTING)
        BatchService.enqueue(
            this,
            JobQueue.JobSpec(
                label = app.appName ?: app.title ?: "应用",
                kind = JobQueue.Kind.EXTRACT,
                input = "https://www.lingguang.com/share/${app.contentId}",
            ),
        )
        tvStatus.text = "已加入批量队列：${app.appName}"
    }

    private fun selectApp(app: ProfileApp) {
        // Return to the main screen with this bundle selected: the main
        // screen reads the bundle from HistoryStore by dir.
        val dir = bundles[profileKey(app)] ?: return
        val intent = Intent(this, MainActivity::class.java)
        intent.putExtra(MainActivity.EXTRA_OPEN_BUNDLE, dir.absolutePath)
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(intent)
    }

    private fun enqueueProfileJob(kind: JobQueue.Kind, label: String) {
        val data = profile ?: return
        // v1.13.0: pre-extraction gate for the PACKAGE job only.
        // PROFILE_EXTRACT writes to the private bundles dir and
        // never needs the grant (same rule as extract-only); the
        // gate's own check would pass it through anyway, so only
        // the packaging path is wrapped.
        val run = {
            BatchService.enqueue(
                this,
                JobQueue.JobSpec(
                    label = "${data.nickName ?: "作者"}：$label",
                    kind = kind,
                    input = LinkCleaner.shareUrl(token),
                ),
            )
            tvStatus.text = "已加入批量队列：$label（${data.apps.size} 个应用，后台继续跑）"
            Toast.makeText(this, "已加入批量队列，后台继续执行", Toast.LENGTH_SHORT).show()
        }
        if (kind == JobQueue.Kind.PROFILE_PACKAGE) AllFilesGate.ensure(this) { run() }
        else run()
    }

    private fun toggleFollow() {
        val data = profile ?: return
        if (FollowedAuthorsStore.isFollowed(this, token)) {
            FollowedAuthorsStore.unfollow(this, token)
            // v1.3.0: stop the periodic re-check for this author.
            AuthorRecheck.cancel(this, token)
            btnFollow.text = "关注作者"
        } else {
            val author = FollowedAuthorsStore.Author(
                token = token,
                nickName = data.nickName,
                userId = data.userId,
                avatar = data.avatar,
                knownIds = ProfileExport.AuthorFollow.knownIds(data.apps),
                lastCheckMillis = System.currentTimeMillis(),
                checkIntervalMinutes = AppSettings.getDefaultRecheckIntervalMinutes(this),
            )
            FollowedAuthorsStore.follow(this, author)
            // v1.3.0: schedule the periodic re-check when the master
            // switch is on. (The first check seeds from knownIds, so
            // the author's existing apps never trigger a notification.)
            if (AppSettings.isAutoRecheckEnabled(this)) {
                AuthorRecheck.schedule(this, author)
            }
            btnFollow.text = "已关注"
        }
    }

    /** One ZIP: apps.json + 清单 + csv + index + covers/ + every extracted bundle. */
    private fun exportProfileZip() {
        val data = profile ?: return
        tvStatus.text = "正在导出主页包…"
        executor.execute {
            try {
                val profileDir = File(File(filesDir, "profiles"), ProfileExport.sanitize(data.nickName, "author"))
                val staged = File(cacheDir, "${data.nickName ?: "author"}_主页包.zip")
                ZipOutputStream(staged.outputStream().buffered()).use { zos ->
                    fun addFile(file: File, entryName: String) {
                        zos.putNextEntry(ZipEntry(entryName))
                        file.inputStream().use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                    fun addDir(dir: File, prefix: String) {
                        dir.walkTopDown().filter { it.isFile }.forEach { f ->
                            addFile(f, prefix + f.relativeTo(dir).invariantSeparatorsPath)
                        }
                    }
                    addDir(profileDir, "主页清单/")
                    for (app in data.apps) {
                        val dir = bundles[profileKey(app)] ?: BundleLibrary.findExisting(
                            File(filesDir, "bundles"), app.appName, app.version, app.contentId,
                        ) ?: continue
                        addDir(dir, "应用/${app.appName ?: dir.name}/")
                    }
                }
                val published = OutputDirs.publish(this, staged, staged.name)
                runOnUiThread {
                    tvStatus.text = "主页包已导出：${published.file?.name ?: published.uri}"
                    Toast.makeText(this, "主页包已导出", Toast.LENGTH_SHORT).show()
                }
                shareFile(staged, "application/zip", "分享主页包")
            } catch (e: Exception) {
                runOnUiThread { tvStatus.text = "导出失败：${e.message}" }
            }
        }
    }

    private fun shareFile(file: File, mime: String, title: String) {
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    /** Reflect BatchService queue states onto the per-item package states. */
    private fun refreshJobStates() {
        val data = profile ?: return
        val adapter = adapter ?: return
        runOnUiThread {
            for (rec in BatchService.queue.all()) {
                val app = data.apps.firstOrNull { it.appName == rec.spec.label } ?: continue
                when (rec.state) {
                    JobQueue.State.DONE -> {
                        if (rec.spec.kind == JobQueue.Kind.EXTRACT ||
                            rec.spec.kind == JobQueue.Kind.EXTRACT_AND_PACKAGE
                        ) {
                            adapter.setState(app, ProfileAdapter.State.DONE)
                        }
                        if (rec.spec.kind == JobQueue.Kind.PACKAGE ||
                            rec.spec.kind == JobQueue.Kind.EXTRACT_AND_PACKAGE
                        ) {
                            adapter.setPackageState(app, "已打包 ✓")
                        }
                    }
                    JobQueue.State.FAILED -> {
                        if (rec.spec.kind == JobQueue.Kind.EXTRACT) {
                            adapter.setState(app, ProfileAdapter.State.FAILED, rec.error)
                        } else {
                            adapter.setPackageState(app, "打包失败：${rec.error ?: ""}")
                        }
                    }
                    JobQueue.State.RUNNING -> {
                        if (rec.spec.kind == JobQueue.Kind.PACKAGE) {
                            adapter.setPackageState(app, "打包中…")
                        }
                    }
                    else -> Unit
                }
            }
        }
    }
}
