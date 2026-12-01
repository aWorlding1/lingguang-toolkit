package com.lingguang.toolkit

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import com.lingguang.toolkit.core.compat.DeviceCompat
import com.lingguang.toolkit.ui.CompatItem
import com.lingguang.toolkit.ui.CompatScreen
import com.lingguang.toolkit.ui.LingguangTheme

/**
 * 兼容性检查 (v1.2.0): Android version, system WebView version (from
 * the WebView package), screen size/density, with a green/amber/red
 * verdict per item and one-line advice. The same report is used as a
 * pre-flight step before packaging (warn, never block).
 *
 * v1.14.0: thin Compose host — renders Claude's CompatScreen with the
 * 4 real checks from collect(), mapped to CompatItem (title =
 * check.title, value = check.detail, hint = check.advice, ok =
 * verdict == OK, actionLabel/onAction = null for ALL items — the old
 * UI had no fix-action buttons and none are invented).
 */
class CompatibilityActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = collect(this)
        val items = report.checks.map { check ->
            CompatItem(
                title = check.title,
                value = check.detail,
                hint = check.advice,
                ok = check.verdict == DeviceCompat.Verdict.OK,
                actionLabel = null,
                onAction = null,
            )
        }
        setContent {
            LingguangTheme {
                CompatScreen(
                    onBack = { finish() },
                    items = items,
                )
            }
        }
    }

    companion object {
        /** Gather the live device inputs (app module) and evaluate (core). */
        fun collect(context: Context): DeviceCompat.Report {
            // v1.14.0 (instruction step 7): the old code asked
            // PackageManager for "com.google.android.webview". Under
            // Android 11+ package visibility that package is hidden
            // (the manifest had no <queries> entry), so
            // getPackageInfo threw NameNotFoundException and the check
            // reported BAD "未找到" on every Android 13 phone — a false
            // positive. WebView.getCurrentWebViewPackage() (API 26+;
            // minSdk is 26, so no version branch) is the dedicated
            // API; null genuinely means no WebView package.
            // DeviceCompat.evaluate() is unchanged — it only takes
            // the version String?.
            val webViewVersion = WebView.getCurrentWebViewPackage()?.versionName
            val metrics: DisplayMetrics = context.resources.displayMetrics
            val widthDp = metrics.widthPixels / metrics.density
            return DeviceCompat.evaluate(
                androidSdk = Build.VERSION.SDK_INT,
                webViewVersion = webViewVersion,
                widthDp = widthDp,
                densityDpi = metrics.densityDpi,
            )
        }

        /** Pre-flight warning text before packaging (null = all OK). */
        fun preflightWarning(context: Context): String? =
            collect(context).preflightWarning
    }
}
