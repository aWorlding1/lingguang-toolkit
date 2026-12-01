package com.lingguang.toolkit.core.compat

/**
 * Device-compatibility evaluation (v1.2.0) — pure JVM logic, no Android
 * APIs, so it is unit-testable. The app module gathers the inputs
 * (Build.VERSION.SDK_INT, the system WebView package version, display
 * metrics) and hands them here; this object turns them into per-item
 * verdicts + one-line advice. Nothing here is a device test result —
 * the thresholds come from what the code actually needs (see README.md
 * "Compatibility").
 */
object DeviceCompat {

    enum class Verdict { OK, WARN, BAD }

    data class Check(
        val title: String,
        val detail: String,
        val verdict: Verdict,
        val advice: String,
    )

    data class Report(val checks: List<Check>) {
        /** The worst verdict across checks; the pre-flight warning uses it. */
        val worst: Verdict
            get() = when {
                checks.any { it.verdict == Verdict.BAD } -> Verdict.BAD
                checks.any { it.verdict == Verdict.WARN } -> Verdict.WARN
                else -> Verdict.OK
            }
        /** Pre-flight before packaging: warn, never block. */
        val preflightWarning: String?
            get() = checks.filter { it.verdict != Verdict.OK }
                .joinToString("\n") { "• ${it.title}：${it.advice}" }
                .takeIf { it.isNotEmpty() }
    }

    /**
     * @param androidSdk Build.VERSION.SDK_INT of the phone.
     * @param webViewVersion versionName of com.google.android.webview, or
     *   null when the WebView package is not found (very old / broken ROM).
     * @param widthDp smallest screen width in dp (for the 36-note: on
     *   screens >= 600dp Android 16 ignores screenOrientation).
     * @param densityDpi DisplayMetrics.densityDpi.
     */
    fun evaluate(
        androidSdk: Int,
        webViewVersion: String?,
        widthDp: Float,
        densityDpi: Int,
    ): Report {
        val checks = ArrayList<Check>()

        checks.add(
            when {
                androidSdk < 26 -> Check(
                    "Android 版本", "Android API $androidSdk",
                    Verdict.BAD,
                    "本应用需要在 Android 8.0（API 26）以上运行",
                )
                androidSdk < 28 -> Check(
                    "Android 版本", "Android API $androidSdk",
                    Verdict.WARN,
                    "可以运行，但打包出的应用默认 targetSdk 28，在此设备上部分新行为不可用",
                )
                else -> Check(
                    "Android 版本", "Android API $androidSdk",
                    Verdict.OK,
                    "支持本应用与打包出的应用",
                )
            },
        )

        val wvMajor = webViewVersion
            ?.split(".")?.firstOrNull()?.toIntOrNull()
        checks.add(
            when {
                webViewVersion == null -> Check(
                    "系统 WebView", "未找到",
                    Verdict.BAD,
                    "打包出的应用用 WebView 运行游戏，请安装或启用 Android System WebView",
                )
                wvMajor == null -> Check(
                    "系统 WebView", webViewVersion,
                    Verdict.WARN,
                    "无法识别 WebView 版本，如游戏打不开请更新 Android System WebView",
                )
                wvMajor < 90 -> Check(
                    "系统 WebView", webViewVersion,
                    Verdict.WARN,
                    "WebView 较旧（建议 90+），请在应用商店更新 Android System WebView",
                )
                else -> Check(
                    "系统 WebView", webViewVersion,
                    Verdict.OK,
                    "版本足够新",
                )
            },
        )

        checks.add(
            Check(
                "屏幕", "${widthDp.toInt()}dp 宽 · $densityDpi dpi",
                Verdict.OK,
                if (widthDp >= 600)
                    "大屏设备（≥600dp）：Android 16 上 screenOrientation 会被忽略，横竖屏选择可能不生效"
                else "手机屏幕，打包的横竖屏选择正常生效",
            ),
        )

        // Packaged APKs need Android 5.0+ (minSdk 21) — any phone that can
        // run this service app (minSdk 26) can run what it packages.
        checks.add(
            Check(
                "打包出的应用", "minSdk 21（Android 5.0+），targetSdk 按打包时选择",
                Verdict.OK,
                "打包出的应用可以在 Android 5.0 以上的设备安装",
            ),
        )
        return Report(checks)
    }

    /**
     * All-files-access policy (v1.2.0, P0) — pure branching on API level:
     * Android 11+ (API 30+) uses MANAGE_EXTERNAL_STORAGE via the Settings
     * page (no runtime permission dialog exists for it); below 11 the
     * classic READ/WRITE_EXTERNAL_STORAGE runtime permissions apply.
     * The Android-side flow lives in the app module (AllFilesAccess.kt);
     * this is the testable decision table.
     */
    object AllFilesAccess {
        /** True when the Settings "all files access" flow applies. */
        fun usesManageAllFiles(apiLevel: Int): Boolean = apiLevel >= 30

        /** The Settings action that opens the all-files grant page, or
         * null below API 30 (there the classic runtime permissions
         * apply instead — there is no Settings page for them). */
        fun grantAction(apiLevel: Int): String? =
            if (apiLevel >= 30) "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION"
            else null

        /** The "package:<pkg>" data Uri for the Settings deep link. */
        fun grantDataUri(packageName: String): String = "package:$packageName"

        /** Runtime permissions to request below API 30. */
        fun legacyPermissions(apiLevel: Int): List<String> =
            if (apiLevel >= 30) emptyList()
            else listOf(
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
            )

        /** True when the user picked the Downloads output dir but the
         * all-files grant is missing — the app must not write there
         * directly and falls back to SAF (ACTION_CREATE_DOCUMENT). */
        fun needsSafFallback(apiLevel: Int, allFilesGranted: Boolean): Boolean =
            apiLevel >= 30 && !allFilesGranted

        /**
         * v1.12.0: pre-extraction gate. True when the chosen output
         * writes to shared Downloads ([writesToSharedDownloads]) and
         * the grant is missing — the UI must prompt FIRST and never
         * start the work and fail halfway. For the private output
         * dir, the grant is never needed.
         *
         * v1.13.0: the v1.12.0 API-30 floor is gone — it was a real
         * gap. Below API 30 the "grant" is the legacy READ/WRITE
         * runtime permissions ([AllFilesAccess.isGranted] abstracts
         * the difference), and [OutputDirs.publish] throws the typed
         * AllFilesAccessException below 30 too when they are missing
         * — so the gate must fire there as well, or the job still
         * fails halfway on Android 8–10.
         */
        fun outputNeedsGrant(
            writesToSharedDownloads: Boolean,
            granted: Boolean,
        ): Boolean = writesToSharedDownloads && !granted

        /**
         * v1.12.0: first-run prompt. Show until granted, once — the
         * app records [promptShownBefore] after the first prompt;
         * later resumes rely on the status chip + the pre-extraction
         * gate instead of nagging on every resume.
         */
        fun shouldShowFirstRunPrompt(granted: Boolean, promptShownBefore: Boolean): Boolean =
            !granted && !promptShownBefore

        /**
         * v1.12.0: true when a failure (message, or a job record's
         * "SimpleName: message" error string) means "all-files access
         * missing". The UI surfaces such failures with a named error
         * + a button to the grant flow — never silently.
         */
        fun isPermissionError(message: String?): Boolean =
            message != null && "未授予全部文件访问权限" in message

        fun isPermissionError(error: Throwable?): Boolean =
            error is AllFilesAccessException || isPermissionError(error?.message)
    }
}
