package com.lingguang.toolkit.core.library

/**
 * Installed-apps "update all" (v1.4.0) — pure planning, no Android
 * APIs, so the rule is unit-testable. The app module lists the
 * installed com.flashapp.* apps (PackageManager) and the bundles it
 * holds; this object decides which ones get an update package.
 *
 * Per installed app: take the NEWEST bundle for that package (highest
 * bundle versionCode). Apply the same [UpdateFlow.decide] rule as the
 * single-app update flow (v1.3.0): the bundle is newer → package it
 * with the bundle's versionCode; otherwise it is up to date and is
 * skipped (the "installed + 1" resolved code is only for a manual
 * single update — update-all never re-packages an app that is already
 * current). An installed app whose signing cert differs from the
 * toolkit's key is skipped with a reason: Android would refuse the
 * install (INSTALL_FAILED_UPDATE_INCOMPATIBLE) and the user must
 * uninstall first.
 */
object UpdateAll {

    data class InstalledApp(
        val packageName: String,
        val versionCode: Int,
        /** True when the installed cert matches the toolkit's key. */
        val certMatches: Boolean,
    )

    data class BundleRef(
        val packageName: String,
        val bundleVersionCode: Int,
        /** Bundle dir path (what the packager job takes as input). */
        val dirPath: String,
    )

    data class UpdatePlan(
        val packageName: String,
        val bundleDirPath: String,
        val installedVersionCode: Int,
        val resolvedVersionCode: Int,
        val resolvedVersionName: String,
    )

    data class Skipped(
        val packageName: String,
        val reason: String,
    )

    data class Plan(
        val updates: List<UpdatePlan>,
        val skipped: List<Skipped>,
    )

    fun plan(installed: List<InstalledApp>, bundles: List<BundleRef>): Plan {
        val newestBundle = bundles
            .groupBy { it.packageName }
            .mapValues { (_, refs) -> refs.maxByOrNull { it.bundleVersionCode }!! }
        val updates = ArrayList<UpdatePlan>()
        val skipped = ArrayList<Skipped>()
        for (app in installed) {
            val bundle = newestBundle[app.packageName]
            if (bundle == null) {
                skipped.add(Skipped(app.packageName, "没有对应的 bundle"))
                continue
            }
            if (!app.certMatches) {
                skipped.add(Skipped(app.packageName, "签名与本机打包密钥不一致，需先卸载再安装"))
                continue
            }
            val decision = UpdateFlow.decide(bundle.bundleVersionCode, app.versionCode)
            if (decision.status != UpdateFlow.Status.UPDATE_AVAILABLE) {
                skipped.add(Skipped(app.packageName, "已是最新（versionCode ${app.versionCode}）"))
                continue
            }
            updates.add(
                UpdatePlan(
                    packageName = app.packageName,
                    bundleDirPath = bundle.dirPath,
                    installedVersionCode = app.versionCode,
                    resolvedVersionCode = decision.resolvedVersionCode,
                    resolvedVersionName = decision.resolvedVersionName,
                ),
            )
        }
        return Plan(updates, skipped)
    }
}
