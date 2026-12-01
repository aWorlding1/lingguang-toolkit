package com.lingguang.toolkit

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.lingguang.toolkit.UiKit.simpleScreen
import com.lingguang.toolkit.core.apk.SelfCheck
import com.lingguang.toolkit.core.apk.Signing
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.io.File
import java.util.concurrent.Executors

/**
 * 自检 (v1.8.0) — the phone proves the packager works, offline.
 *
 * The user questioned whether the app really works on a real phone.
 * This screen runs the whole chain on the device itself: copy the
 * embedded SQ template + the embedded sample bundle, package it
 * with the REAL on-device signing key (the same key production
 * packaging uses), re-verify the produced APK (manifest / signature
 * / alignment), and exercise a PackageInstaller session WITHOUT
 * installing anything (SessionInstaller.dryRun creates the session,
 * streams the bytes in, then abandons it — never commits).
 *
 * No network anywhere in this flow — it works fully offline.
 * v1.9.0: two modes — the embedded sample (as before) and a REAL
 * extracted bundle picked from the library ("用素材包自检…"). The
 * real-bundle run is the same six steps with the same template +
 * real signing key, only the bundle, the package name/version (from
 * its _meta.json) and the targetSdk (from the active preset) change.
 * The report is labelled with the bundle's name so a shared report
 * says what was actually checked.
 */
class SelfCheckActivity : AppCompatActivity() {

    private val executor = Executors.newSingleThreadExecutor()
    private lateinit var resultsContainer: LinearLayout
    private lateinit var tvVerdict: TextView
    private lateinit var btnShare: com.google.android.material.button.MaterialButton
    private lateinit var progress: LinearProgressIndicator
    private var lastReport: SelfCheck.Report? = null
    @Volatile private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = simpleScreen("自检")
        col.addView(UiKit.body(this,
            "本机自检：先用一段真实的分享文案离线验证链接解析（粘贴 → 清理 → Referer），" +
            "再用内置的样例包走一遍完整的打包链路（打包 → 清单 → 签名 → 对齐 → 素材完整性 → 安装会话演练），" +
            "用的是正式打包同一把签名钥匙。离线可用，不联网；安装会话只创建、不提交，什么都不会装上。",
        ))
        col.addView(UiKit.ctaButton(this, "开始自检") { runSelfCheck() })
        // v1.9.0: run the same harness against a REAL extracted
        // bundle from the library instead of the embedded sample.
        col.addView(UiKit.tonalButton(this, "用素材包自检…") { pickBundleForSelfCheck() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 16 }
        })
        progress = UiKit.progressBar(this).apply { visibility = View.GONE }
        col.addView(progress)
        resultsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        resultsContainer.addView(UiKit.emptyState(
            this, R.drawable.ic_check_circle,
            "还没开始自检",
            "点「开始自检」，每一步的结果会实时显示在这里。",
        ))
        col.addView(resultsContainer)
        tvVerdict = TextView(this).apply {
            setTextAppearance(R.style.TextAppearance_Toolkit_Title)
            setPadding(0, 24, 0, 0)
        }
        col.addView(tvVerdict)
        btnShare = UiKit.tonalButton(this, "分享报告") { shareReport() }.apply {
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = 24 }
        }
        col.addView(btnShare)
        col.addView(UiKit.outlinedButton(this, "返回") { finish() })
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }

    /** v1.9.0: pick a real extracted bundle to self-check. */
    private fun pickBundleForSelfCheck() {
        if (running) return
        val bundles = com.lingguang.toolkit.core.library.BundleLibrary
            .scanBundles(File(filesDir, "bundles"))
        if (bundles.isEmpty()) {
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("没有素材包")
                .setMessage("素材库里还没有提取过的 bundle——先提取一个应用，再回来用它自检。")
                .setPositiveButton("知道了", null)
                .show()
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("选一个素材包自检")
            .setMessage("自检会用正式打包同一把钥匙，把这个素材包真的打成 APK 再校验一遍（清单 / 签名 / 对齐 / 安装会话演练），离线可用，什么都不会装上。")
            .setItems(bundles.map { info ->
                "${info.name}${info.version?.let { " v$it" } ?: ""}（${info.files} 个文件）"
            }.toTypedArray()) { _, which ->
                val info = bundles[which]
                val meta = com.lingguang.toolkit.core.extract.MetaJson.read(info.dir)
                val (versionCode, versionName) =
                    com.lingguang.toolkit.core.extract.PackageNaming
                        .versionFromMeta(meta?.version ?: info.version)
                val segment = com.lingguang.toolkit.core.extract.PackageNaming
                    .deriveSegment(info.name)
                val packageName = segment?.let { "${PresetStore.active(this).packagePrefix}.$it" }
                    ?: com.lingguang.toolkit.core.extract.PackageNaming.packageFor(info.name, 0)
                runSelfCheck(
                    bundleDir = info.dir,
                    bundleLabel = info.name,
                    packageName = packageName,
                    versionCode = versionCode,
                    versionName = versionName,
                    appLabel = meta?.appName ?: info.name,
                    targetSdk = PresetStore.active(this).targetSdk,
                )
            }
            .setNegativeButton("取消", null)
            .show()
    }

    /** Recursively copy one asset dir into [dest] (files + subdirs). */
    private fun copyAssetDir(assetPath: String, dest: File) {
        for (name in assets.list(assetPath).orEmpty()) {
            val childAsset = "$assetPath/$name"
            val childDest = File(dest, name)
            // AssetManager.list returns the subdir's entries too, so
            // a non-empty list means a directory; an empty list means
            // a file (or an empty directory — copied as a dir, which
            // is harmless: the packager only ships files).
            val children = assets.list(childAsset).orEmpty()
            if (children.isNotEmpty()) {
                childDest.mkdirs()
                copyAssetDir(childAsset, childDest)
            } else {
                assets.open(childAsset).use { input ->
                    childDest.outputStream().use { input.copyTo(it) }
                }
            }
        }
    }

    private fun runSelfCheck() {
        runSelfCheck(
            bundleDir = null, // null = the embedded sample bundle
            bundleLabel = "样例包",
            packageName = "com.flashapp.selfcheck",
            versionCode = 1,
            versionName = "1.0.1",
            appLabel = "自检样例",
            targetSdk = 28,
        )
    }

    private fun runSelfCheck(
        bundleDir: File?,
        bundleLabel: String,
        packageName: String,
        versionCode: Int,
        versionName: String,
        appLabel: String,
        targetSdk: Int,
    ) {
        if (running) return
        running = true
        resultsContainer.removeAllViews()
        resultsContainer.addView(UiKit.body(this, "正在自检（$bundleLabel）…"))
        tvVerdict.text = ""
        progress.visibility = View.VISIBLE
        btnShare.isEnabled = false
        lastReport = null
        executor.execute {
            try {
                // (a) template asset → cacheDir (same pattern as
                // BatchService.copyTemplateAsset). v1.9.0: the asset
                // follows the targetSdk (28 → template-sq.apk, else
                // template-<n>.apk); the self-check is portrait.
                val assetName = com.lingguang.toolkit.core.apk.ApkPackager
                    .templateAssetFor(targetSdk, com.lingguang.toolkit.core.apk.ApkPackager.Orientation.PORTRAIT)
                val template = File(cacheDir, assetName)
                if (!template.exists()) {
                    assets.open(assetName).use { input ->
                        template.outputStream().use { input.copyTo(it) }
                    }
                }
                // (b) the bundle under test: the embedded sample is
                // fresh-copied every run; a real bundle is used
                // as-is from the library (never modified).
                val dir = if (bundleDir == null) {
                    File(filesDir, "selfcheck-bundle").apply {
                        deleteRecursively(); mkdirs()
                    }.also { fresh ->
                        // v1.10.0 hardening: RECURSIVE copy — the
                        // sample bundle mirrors a real extracted
                        // bundle (assets/ subdir, media, icons). The
                        // old flat loop only copied top-level files:
                        // assets.open("selfcheck/assets") throws
                        // (a directory is not a file), so the whole
                        // self-check would have crashed the moment
                        // the sample gained a subdirectory.
                        copyAssetDir("selfcheck", fresh)
                    }
                } else {
                    bundleDir
                }
                // (c) the REAL signing key — the same key production
                // packaging uses, so the check proves the real path.
                val key = Signing.loadOrCreateKeystore(
                    File(filesDir, "keystore.p12"),
                    "lingguang-toolkit".toCharArray(),
                )
                val workDir = File(cacheDir, "selfcheck-work").apply {
                    deleteRecursively(); mkdirs()
                }
                val report = SelfCheck.run(
                    templateApk = template,
                    bundleDir = dir,
                    workDir = workDir,
                    installDryRun = { apk ->
                        when (val r = SessionInstaller.dryRun(this, apk, packageName)) {
                            is SessionInstaller.DryRunOutcome.Ok ->
                                SelfCheck.DryRunResult(
                                    true,
                                    "会话 #${r.sessionId} 已创建，写入 ${r.bytesWritten} B，已放弃（未安装）",
                                )
                            is SessionInstaller.DryRunOutcome.Failed ->
                                SelfCheck.DryRunResult(false, r.cause)
                        }
                    },
                    signingKey = key,
                    packageName = packageName,
                    versionCode = versionCode,
                    versionName = versionName,
                    appLabel = appLabel,
                    targetSdk = targetSdk,
                    bundleLabel = bundleLabel,
                )
                runOnUiThread { showReport(report) }
            } catch (e: Exception) {
                runOnUiThread {
                    resultsContainer.removeAllViews()
                    resultsContainer.addView(UiKit.body(this,
                        "自检本身出错，没能跑完：" +
                        "${e.javaClass.simpleName}: ${e.message ?: "未知错误"}",
                    ))
                    tvVerdict.text = "结论：自检未完成。"
                    tvVerdict.setTextColor(
                        androidx.core.content.ContextCompat.getColor(this, R.color.status_error),
                    )
                    progress.visibility = View.GONE
                    running = false
                }
            }
        }
    }

    private fun showReport(report: SelfCheck.Report) {
        lastReport = report
        progress.visibility = View.GONE
        resultsContainer.removeAllViews()
        for (step in report.steps) {
            val card = UiKit.card(this)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            card.addView(inner)
            val header = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            header.addView(TextView(this).apply {
                text = step.name
                setTextAppearance(R.style.TextAppearance_Toolkit_Title)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            header.addView(UiKit.statusChip(
                this,
                if (step.passed) "通过" else "失败",
                if (step.passed) UiKit.Status.OK else UiKit.Status.BAD,
            ))
            inner.addView(header)
            inner.addView(UiKit.label(this, "${step.detail}（${step.millis} ms）").apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = 8 }
            })
            resultsContainer.addView(card)
        }
        tvVerdict.text = if (report.ok) {
            "结论：自检全部通过，打包链路在本机上可用。"
        } else {
            "结论：自检未通过，请看上面标「失败」的步骤。"
        }
        tvVerdict.setTextColor(
            androidx.core.content.ContextCompat.getColor(
                this,
                if (report.ok) R.color.status_success else R.color.status_error,
            ),
        )
        btnShare.isEnabled = true
        running = false
    }

    private fun shareReport() {
        val report = lastReport ?: return
        val file = File(cacheDir, "selfcheck-report.txt")
        file.writeText(report.formatText(), Charsets.UTF_8)
        val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "分享自检报告"))
    }
}
