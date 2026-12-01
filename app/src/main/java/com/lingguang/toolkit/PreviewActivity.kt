package com.lingguang.toolkit

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.library.BundleLibrary
import java.io.File
import java.util.concurrent.Executors

/**
 * In-app preview of an extracted bundle, served over http://127.0.0.1 by
 * [LocalPreviewServer]. WebView settings mirror the packaged APK's player
 * (see SKILL.md template inspection): JavaScript on, DOM storage on, file
 * access on, mixed content allowed.
 *
 * v1.4.0: the preview is the pre-packaging check — it shows the exact
 * targetSdk / orientation the bundle will be packaged with (the
 * packager picks the template variant for that pair, so the preview
 * header names it), plus the package name, version and size; [分享应用卡片]
 * shares a composed card PNG, and [打包这个应用] enqueues the package
 * job with the same preset the preview describes.
 */
class PreviewActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_URL = "url"
        const val EXTRA_BUNDLE_DIR = "bundle_dir"
        const val EXTRA_APP_NAME = "app_name"
        const val EXTRA_VERSION = "version"
        const val EXTRA_SIZE = "size"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_TARGET_SDK = "target_sdk"
        const val EXTRA_ORIENTATION = "orientation"
        const val EXTRA_PRESET_NAME = "preset_name"
    }

    private lateinit var webView: WebView
    private val executor = Executors.newSingleThreadExecutor()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        // v1.8.0: app bar with back + typed header (was: bare text).
        val toolbar = com.google.android.material.appbar.MaterialToolbar(this).apply {
            title = intent.getStringExtra(EXTRA_APP_NAME) ?: "预览"
            setNavigationIcon(R.drawable.ic_back)
            setNavigationOnClickListener { finish() }
        }
        root.addView(toolbar)
        val meta = UiKit.label(this, "").apply {
            setPadding(32, 16, 32, 8)
            text = buildString {
                append(intent.getStringExtra(EXTRA_APP_NAME) ?: "应用")
                intent.getStringExtra(EXTRA_VERSION)?.let { append(" v$it") }
                intent.getStringExtra(EXTRA_SIZE)?.let { append(" · $it") }
                append("\n包名：${intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: "—"}")
                val target = intent.getIntExtra(EXTRA_TARGET_SDK, 28)
                val orientation = intent.getStringExtra(EXTRA_ORIENTATION) ?: "PORTRAIT"
                append("\n打包设置：targetSdk $target · ${if (orientation == "LANDSCAPE") "横屏" else "竖屏"}（按此设置打包）")
            }
        }
        root.addView(meta)
        webView = WebView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f,
            )
        }
        with(webView.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            allowFileAccessFromFileURLs = true
            allowUniversalAccessFromFileURLs = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
        }
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
        root.addView(webView)
        val btns = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(32, 16, 32, 32)
        }
        val btnShareCard = UiKit.tonalButton(this, "分享应用卡片") { shareAppCard() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnPackage = UiKit.filledButton(this, "打包这个应用") { packageThisApp() }.apply {
            layoutParams = LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = 16
            }
        }
        btns.addView(btnShareCard)
        btns.addView(btnPackage)
        root.addView(btns)
        setContentView(root)
        intent.getStringExtra(EXTRA_URL)?.let { webView.loadUrl(it) }
    }

    private fun shareAppCard() {
        // v1.5.0: pick a card style first (remembered across shares).
        val styles = com.lingguang.toolkit.core.library.AppCardModel.Style.values()
        val current = com.lingguang.toolkit.core.library.AppCardModel.styleFromName(
            AppSettings.getAppCardStyle(this),
        )
        val labels = styles.map {
            com.lingguang.toolkit.core.library.AppCardModel.styleLabel(it)
        }.toTypedArray()
        val checked = styles.indexOf(current).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("卡片样式")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                val style = styles[which]
                AppSettings.setAppCardStyle(this, style.name)
                dialog.dismiss()
                buildAndShareCard(style)
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun buildAndShareCard(style: com.lingguang.toolkit.core.library.AppCardModel.Style) {
        val bundleDir = intent.getStringExtra(EXTRA_BUNDLE_DIR)?.let { File(it) }
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: "灵光应用"
        val version = intent.getStringExtra(EXTRA_VERSION) ?: ""
        val size = intent.getStringExtra(EXTRA_SIZE) ?: ""
        val pkg = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: ""
        executor.execute {
            try {
                val cover = bundleDir?.let { AppCard.loadCover(it) }
                val bitmap = AppCard.buildCard(this, cover, appName, version, size, pkg, style)
                runOnUiThread { AppCard.shareCard(this, bitmap, appName) }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "生成卡片失败：${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun packageThisApp() {
        val bundleDir = intent.getStringExtra(EXTRA_BUNDLE_DIR) ?: run {
            Toast.makeText(this, "没有可打包的 bundle", Toast.LENGTH_SHORT).show()
            return
        }
        val appName = intent.getStringExtra(EXTRA_APP_NAME) ?: File(bundleDir).name
        // v1.13.0: pre-extraction gate — this PACKAGE job publishes
        // to the chosen output folder, so prompt for the grant FIRST
        // instead of letting the job fail at publish time.
        AllFilesGate.ensure(this) {
            BatchService.enqueue(
                this,
                JobQueue.JobSpec(
                    label = appName,
                    kind = JobQueue.Kind.PACKAGE,
                    input = bundleDir,
                    presetName = intent.getStringExtra(EXTRA_PRESET_NAME),
                ),
            )
            Toast.makeText(this, "已加入打包队列：$appName", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        executor.shutdownNow()
        PreviewServerHolder.stop()
        webView.destroy()
        super.onDestroy()
    }
}
