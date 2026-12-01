package com.template.lingguang

import android.annotation.SuppressLint
import android.app.Activity
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.DownloadListener
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher

/**
 * Player shell activity (v1.12.0, source-built; see docs/shell-spec.md).
 *
 * Behaviour contract, transcribed from the apktool decode of the old
 * binary template (`mt.webapp.setwebapp` + `fh` WebView setup):
 *  - loads `file:///android_asset/webapp/index.html` (or the VIEW
 *    intent's URL when launched from a link, as the old VIEW
 *    intent-filter allowed)
 *  - the old template's WebSettings, minus the deprecated no-ops
 *    (setRenderPriority, setSavePassword, setSaveFormData)
 *  - immersive fullscreen at startup (the old SQ template's
 *    `whole=true` → `entire(true)` path; the H template never called
 *    it, so landscape builds gain fullscreen here)
 *  - back: WebView history first, else double-press-to-exit within
 *    2 s with the `再按一次退出` toast (the old `onKeyDown` BACK
 *    branch, minus its floating-window / JS-hook / multi-window
 *    paths, which belonged to the builder platform, not the game)
 *  - target 36: `OnBackInvokedCallback` on the dispatcher, calling
 *    the same `handleBack()`; below 36 the `onBackPressed()` path
 *    runs (mirrors the old smali migration, which registered the
 *    callback only for target 36)
 *  - downloads go to `DownloadManager` (visible-on-completion
 *    notification, `DIRECTORY_DOWNLOADS`); [DownloadReceiver] opens
 *    a finished download.
 *
 * v1.13.0 audit fixes (the old `fp` WebChromeClient / `fj`
 * WebViewClient did more than the v1.12.0 shell — see
 * docs/shell-spec.md "Audit findings"):
 *  - `onCreateWindow` / `onCloseWindow`: the old client created a
 *    new WebView for `window.open()` and kept a multi-window list;
 *    the v1.12.0 shell set `setSupportMultipleWindows(true)` but had
 *    no `onCreateWindow`, so popups silently failed. A popup now
 *    opens as an overlay WebView (same settings/clients); back
 *    closes it first.
 *  - `onShowFileChooser`: the old client launched a picker intent;
 *    the v1.12.0 shell had none, so `<input type=file>` did nothing.
 *    A chooser now runs via `ACTION_GET_CONTENT`
 *    (`startActivityForResult` — the deprecated API, deliberately:
 *    this shell is a plain `Activity` and the Activity Result API
 *    would need a `ComponentActivity` base + a new dependency).
 *  - `onReceivedSslError`: the old client called
 *    `handler.proceed()`; the v1.12.0 shell used the default
 *    (cancel), so an https subresource with a broken certificate
 *    failed silently. Proceeding is replicated with the trade-off
 *    stated at the call site.
 *
 * Deliberately NOT here: the old `webapp` JS bridge (~100 methods),
 * the floating window, pull-to-refresh, the popup download-confirm
 * dialog, and the `whole`/`level`/`serve`/`sign` meta-data + the
 * encrypted res/raw blobs. See docs/shell-spec.md.
 */
class PlayerActivity : Activity() {

    companion object {
        const val ASSET_URL = "file:///android_asset/webapp/index.html"
        private const val DOUBLE_PRESS_MS = 2000L
        private const val FILE_CHOOSER_REQUEST = 9001
    }

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var webViewClient: WebViewClient
    private lateinit var webChromeClient: WebChromeClient
    private lateinit var downloadListener: DownloadListener
    private var lastBackPressMs = 0L
    private var backCallback: OnBackInvokedCallback? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var popupWebView: WebView? = null
    private var fileChooserCallback: ValueCallback<Array<Uri>>? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        root = FrameLayout(this)
        webView = WebView(this)
        root.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        setContentView(root)

        createClients()
        applyImmersiveFullscreen()
        configureWebView(webView)

        val startUrl =
            if (intent?.action == Intent.ACTION_VIEW) {
                intent.dataString?.takeIf { it.isNotEmpty() }
            } else {
                null
            } ?: ASSET_URL
        webView.loadUrl(startUrl)

        // Target-36 back migration: on Android 16 the platform no
        // longer dispatches KEYCODE_BACK to onKeyDown/onBackPressed
        // for target-36 apps; the dispatcher callback is the only
        // back path. Below 36, onBackPressed() below handles it.
        if (Build.VERSION.SDK_INT >= 33 &&
            applicationInfo.targetSdkVersion >= 36
        ) {
            val callback = OnBackInvokedCallback { handleBack() }
            backCallback = callback
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                callback,
            )
        }
    }

    /**
     * The shared clients, built once and assigned to the main
     * WebView and to every popup WebView (the old template's `fj` /
     * `fp` were also shared across its multi-window list).
     */
    private fun createClients() {
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest,
            ): Boolean = shouldOverride(request.url)

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                shouldOverride(Uri.parse(url))

            /**
             * http(s)/file/about: stay in the WebView (the old
             * client's fall-through to super); anything else goes to
             * an external ACTION_VIEW intent when one resolves, and
             * is otherwise swallowed.
             */
            private fun shouldOverride(uri: Uri): Boolean {
                when (uri.scheme?.lowercase()) {
                    "http", "https", "file", "about" -> return false
                }
                return try {
                    val intent = Intent(Intent.ACTION_VIEW, uri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (intent.resolveActivity(packageManager) != null) {
                        startActivity(intent)
                    }
                    true
                } catch (_: Exception) {
                    true
                }
            }

            /**
             * v1.13.0: matches the old template's `fj`
             * (`handler.proceed()`). Trade-off, stated plainly:
             * packaged games load https subresources (CDN assets)
             * from hosts whose certificates are sometimes broken,
             * and a cancelled load breaks the game silently. This
             * weakens TLS for the game WebView — a MITM could serve
             * altered game assets — but the packaged apps are
             * sideloaded (not Play-distributed) and the main page
             * itself is a local file:// asset, so only https
             * subresources are affected.
             */
            override fun onReceivedSslError(
                view: WebView,
                handler: SslErrorHandler,
                error: SslError,
            ) {
                handler.proceed()
            }
        }

        webChromeClient = object : WebChromeClient() {
            // Fullscreen <video>: show the custom view over the
            // WebView, restore on hide.
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                (window.decorView as ViewGroup).addView(
                    view,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    ),
                )
                webView.visibility = View.GONE
                popupWebView?.visibility = View.GONE
                applyImmersiveFullscreen()
            }

            override fun onHideCustomView() {
                val view = customView ?: return
                (window.decorView as ViewGroup).removeView(view)
                customView = null
                webView.visibility = View.VISIBLE
                popupWebView?.visibility = View.VISIBLE
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
            }

            /**
             * v1.13.0: the old template's `fp.onCreateWindow`
             * created a new WebView for `window.open()` and kept it
             * in a multi-window list (back switched windows). The
             * v1.12.0 shell had no override, so popups silently
             * failed despite `setSupportMultipleWindows(true)`.
             * One overlay popup at a time: opening a second popup
             * replaces the first; back (or `window.close()`) closes
             * it and returns to the main WebView.
             */
            override fun onCreateWindow(
                view: WebView,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message,
            ): Boolean {
                return try {
                    closePopup()
                    val popup = WebView(this@PlayerActivity)
                    configureWebView(popup)
                    root.addView(
                        popup,
                        FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        ),
                    )
                    popupWebView = popup
                    val transport = resultMsg.obj as WebView.WebViewTransport
                    transport.webView = popup
                    resultMsg.sendToTarget()
                    true
                } catch (_: Exception) {
                    false
                }
            }

            override fun onCloseWindow(view: WebView) {
                if (view == popupWebView) closePopup()
            }

            /**
             * v1.13.0: the old template's `fp.onShowFileChooser`
             * launched a picker intent; the v1.12.0 shell had no
             * override, so `<input type=file>` did nothing. The
             * chooser runs via `ACTION_GET_CONTENT`; the result is
             * delivered to the callback in [onActivityResult].
             */
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams,
            ): Boolean {
                fileChooserCallback?.onReceiveValue(null)
                fileChooserCallback = callback
                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = params.acceptTypes.firstOrNull()?.takeIf { it.isNotBlank() } ?: "*/*"
                    if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(
                        Intent.createChooser(intent, "选择文件"),
                        FILE_CHOOSER_REQUEST,
                    )
                    true
                } catch (_: Exception) {
                    fileChooserCallback = null
                    false
                }
            }
        }

        downloadListener = DownloadListener { url, _, contentDisposition, mimeType, _ ->
            val fileName = URLUtil.guessFileName(url, contentDisposition, mimeType)
            val request = DownloadManager.Request(Uri.parse(url))
                .setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
                )
                .setTitle(fileName)
                .setMimeType(mimeType)
                .setAllowedNetworkTypes(
                    DownloadManager.Request.NETWORK_WIFI or
                        DownloadManager.Request.NETWORK_MOBILE,
                )
                .setAllowedOverRoaming(true)
                .setVisibleInDownloadsUi(true)
                .setAllowedOverMetered(true)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    fileName,
                )
            @Suppress("DEPRECATION")
            request.allowScanningByMediaScanner()
            val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(this, "开始下载", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * The old template's `fh.b()` WebView setup, applied to any
     * WebView this activity owns (main + popup). The settings are
     * transcribed from the apktool decode (see docs/shell-spec.md),
     * minus the deprecated no-ops (setRenderPriority, setSavePassword,
     * setSaveFormData).
     */
    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView(wv: WebView) {
        val settings: WebSettings = wv.settings
        // Transcribed from the old template's fh.b() initializer.
        settings.javaScriptEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.loadsImagesAutomatically = true
        settings.allowFileAccessFromFileURLs = true
        settings.allowUniversalAccessFromFileURLs = true
        settings.defaultTextEncodingName = "utf-8"
        settings.builtInZoomControls = true
        settings.setSupportZoom(true)
        settings.setGeolocationEnabled(true)
        settings.displayZoomControls = false
        settings.mediaPlaybackRequiresUserGesture = false
        settings.blockNetworkImage = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.domStorageEnabled = true
        @Suppress("DEPRECATION")
        settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.SINGLE_COLUMN
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        // Old value was 0 (MIXED_CONTENT_ALWAYS_ALLOW). The bundle is
        // a file:// page, so mixed-content rules barely apply; keep
        // the template's value so http subresources keep loading.
        @Suppress("DEPRECATION")
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        WebView.setWebContentsDebuggingEnabled(false)
        wv.isVerticalScrollBarEnabled = false
        wv.isHorizontalScrollBarEnabled = false
        wv.isHapticFeedbackEnabled = false

        wv.webViewClient = webViewClient
        wv.webChromeClient = webChromeClient
        wv.setDownloadListener(downloadListener)
        // The old template's long-click listener (`fi`) fired a
        // builder-platform JS hook (dead for packaged games: the hook
        // string is empty) and returned false; consuming the event
        // here suppresses the default long-press selection menu,
        // which is the right game-player behaviour.
        wv.setOnLongClickListener { true }
    }

    private fun closePopup() {
        val popup = popupWebView ?: return
        popupWebView = null
        popup.stopLoading()
        (popup.parent as? ViewGroup)?.removeView(popup)
        popup.destroy()
    }

    private fun applyImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                )
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveFullscreen()
    }

    /**
     * The old onKeyDown BACK branch, minus the builder-platform
     * paths (floating window, JS back-hook): fullscreen-video
     * custom view first, then the popup window (the old
     * multi-window switch, collapsed to close-and-return), then
     * WebView history, else double-press-to-exit within 2 s.
     * The priority is decided by [ShellBackPress] (pure, tested).
     */
    private fun handleBack() {
        val decision = ShellBackPress.decide(
            hasCustomView = customView != null,
            hasPopup = popupWebView != null,
            canGoBack = webView.canGoBack(),
            nowMs = System.currentTimeMillis(),
            lastBackMs = lastBackPressMs,
        )
        lastBackPressMs = decision.lastBackMs
        when (decision.action) {
            ShellBackPress.Action.HIDE_CUSTOM_VIEW ->
                webView.webChromeClient?.onHideCustomView()
            ShellBackPress.Action.CLOSE_POPUP -> closePopup()
            ShellBackPress.Action.GO_BACK -> webView.goBack()
            ShellBackPress.Action.SHOW_EXIT_HINT ->
                Toast.makeText(this, "再按一次退出", Toast.LENGTH_SHORT).show()
            ShellBackPress.Action.EXIT -> finish()
        }
    }

    @Deprecated("Use the OnBackInvokedCallback path on API 33+ / target 36")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        handleBack()
    }

    @Deprecated("File chooser result (see onShowFileChooser)")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != FILE_CHOOSER_REQUEST) return
        val callback = fileChooserCallback ?: return
        fileChooserCallback = null
        if (resultCode != RESULT_OK || data == null) {
            callback.onReceiveValue(null)
            return
        }
        val uris = ArrayList<Uri>()
        data.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) uris.add(clip.getItemAt(i).uri)
        }
        data.data?.let { uris.add(it) }
        callback.onReceiveValue(uris.toTypedArray())
    }

    override fun onDestroy() {
        backCallback?.let {
            if (Build.VERSION.SDK_INT >= 33) {
                onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it)
            }
        }
        backCallback = null
        closePopup()
        webView.stopLoading()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}
