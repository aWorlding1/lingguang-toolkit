package com.lingguang.toolkit

import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AlertDialog
import com.lingguang.toolkit.core.compat.DeviceCompat

/**
 * All-files-access gate (v1.12.0) — one place for the "grant first,
 * never fail halfway" rule, shared by MainActivity and BatchActivity:
 *
 *  - [needsGrant]: true only when the chosen output writes to shared
 *    Downloads and the grant is missing. Extract-only work writes to
 *    the app's private bundle dir and never needs the grant, so it is
 *    never gated.
 *  - [ensure]: run the action only after the grant is in place;
 *    otherwise show the prompt FIRST and do not start the work.
 *  - [showPermissionFailure]: a file operation that DID fail for lack
 *    of the grant surfaces a NAMED error with a button to the grant
 *    flow — never a silent failure, never a bare toast.
 */
object AllFilesGate {

    /** True when the current output choice needs the grant and it is missing. */
    fun needsGrant(context: Context): Boolean =
        DeviceCompat.AllFilesAccess.outputNeedsGrant(
            AppSettings.getOutputChoice(context) == AppSettings.OUTPUT_DOWNLOADS,
            AllFilesAccess.isGranted(context),
        )

    /**
     * Run [action] only when the grant is in place (or not needed).
     * Otherwise show the prompt first and return false — the work
     * never starts, so it can never fail halfway.
     *
     * v1.13.0: the wording is API-aware — below API 30 there is no
     * "全部文件访问权限", only the legacy storage runtime
     * permissions, and the grant flow is a permission dialog, not
     * the Settings page.
     */
    fun ensure(activity: Activity, action: () -> Unit): Boolean {
        if (!needsGrant(activity)) {
            action()
            return true
        }
        val legacy = Build.VERSION.SDK_INT < 30
        AlertDialog.Builder(activity)
            .setTitle(if (legacy) "需要存储权限" else "需要全部文件访问权限")
            .setMessage(
                if (legacy) {
                    "你选了把成品保存到“下载/灵光打包”。没有存储权限" +
                        "（读写外部存储），文件放不到指定文件夹——请先授予，再继续提取。"
                } else {
                    "你选了把成品保存到“下载/灵光打包”。没有“全部文件访问权限”，" +
                        "文件放不到指定文件夹——请先授予，再继续提取。"
                },
            )
            .setPositiveButton("去授予") { _, _ -> AllFilesAccess.request(activity) }
            .setNegativeButton("取消", null)
            .show()
        return false
    }

    /** Named permission failure + a button to the grant flow. */
    fun showPermissionFailure(activity: Activity, detail: String?) {
        val legacy = Build.VERSION.SDK_INT < 30
        AlertDialog.Builder(activity)
            .setTitle(if (legacy) "保存失败：没有存储权限" else "保存失败：没有全部文件访问权限")
            .setMessage(
                if (legacy) {
                    "这次失败是因为没有授予存储权限（读写外部存储），" +
                        "成品写不到“下载/灵光打包”。\n\n" +
                        "去授予后，重新提取即可。已经提取好的应用不受影响。\n" +
                        (detail?.takeIf { it.isNotBlank() }?.let { "\n详情：$it" } ?: "")
                } else {
                    "这次失败是因为没有授予“全部文件访问权限”，成品写不到“下载/灵光打包”。\n\n" +
                        "去设置里授予后，重新提取即可。已经提取好的应用不受影响。\n" +
                        (detail?.takeIf { it.isNotBlank() }?.let { "\n详情：$it" } ?: "")
                },
            )
            .setPositiveButton(if (legacy) "去授予" else "去设置授予") { _, _ ->
                AllFilesAccess.request(activity)
            }
            .setNegativeButton("知道了", null)
            .show()
    }
}
