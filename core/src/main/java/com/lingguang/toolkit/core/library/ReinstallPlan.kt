package com.lingguang.toolkit.core.library

/**
 * Cert-mismatch one-tap reinstall (v1.6.0) — pure planning, no Android
 * APIs, so the rule is unit-testable. When the installed app's signing
 * cert differs from the toolkit's on-device key, Android refuses an
 * update install (INSTALL_FAILED_UPDATE_INCOMPATIBLE) and the user
 * must uninstall first. The library row offers 卸载重装： the new APK
 * is packaged FIRST (same package name, versionCode per
 * [UpdateFlow.decide]), and only then does the activity chain
 * uninstall intent → (on result) install intent of the new APK —
 * reusing the ChainedInstall chaining pattern (one intent at a time,
 * each returning before the next starts; failures named, never
 * silently skipped).
 *
 * Skip rules (every skip lands in [Skipped] with a reason):
 * - no bundle for the package → nothing to package, no reinstall;
 * - the installed cert MATCHES the toolkit key → a plain update
 *   works, reinstall is unnecessary (UpdateAll already covers it);
 * - the bundle is not newer AND the resolved code would not change
 *   anything is NOT a skip: the reinstall re-packages with
 *   installed + 1 (same rule as a manual single update), so the
 *   reinstalled app is always a fresh versionCode.
 */
object ReinstallPlan {

    data class Plan(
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

    data class Result(
        val plan: Plan?,
        val skipped: Skipped?,
    )

    /**
     * Plan the reinstall for one installed app. [bundle] is the
     * NEWEST bundle for the package (highest bundle versionCode);
     * [certMatches] is false when the installed cert differs from
     * the toolkit's key.
     */
    fun plan(
        packageName: String,
        installedVersionCode: Int,
        certMatches: Boolean,
        bundle: UpdateAll.BundleRef?,
    ): Result {
        if (bundle == null) {
            return Result(null, Skipped(packageName, "没有对应的 bundle，无法重新打包"))
        }
        if (certMatches) {
            return Result(
                null,
                Skipped(packageName, "签名与本机打包密钥一致，直接更新即可，不用卸载重装"),
            )
        }
        val decision = UpdateFlow.decide(bundle.bundleVersionCode, installedVersionCode)
        return Result(
            Plan(
                packageName = packageName,
                bundleDirPath = bundle.dirPath,
                installedVersionCode = installedVersionCode,
                resolvedVersionCode = decision.resolvedVersionCode,
                resolvedVersionName = decision.resolvedVersionName,
            ),
            null,
        )
    }

    // ---- v1.7.0: batch reinstall-all for cert-mismatch apps --------

    data class AllResult(
        val plans: List<Plan>,
        val skipped: List<Skipped>,
    )

    /**
     * Plan reinstalls for every cert-mismatch app at once (the
     * [更新全部] flow's second half — v1.6.0 planned them one at a
     * time from the row button). Apps whose cert matches are NOT
     * reinstalls (UpdateAll.plan already covers them as plain
     * updates) and are skipped here with a reason, so the two plans
     * never double-cover the same app.
     */
    fun planAll(
        installed: List<UpdateAll.InstalledApp>,
        bundles: List<UpdateAll.BundleRef>,
    ): AllResult {
        val newestBundle = bundles
            .groupBy { it.packageName }
            .mapValues { (_, refs) -> refs.maxByOrNull { it.bundleVersionCode }!! }
        val plans = ArrayList<Plan>()
        val skipped = ArrayList<Skipped>()
        for (app in installed.sortedBy { it.packageName }) {
            val result = plan(app.packageName, app.versionCode, app.certMatches, newestBundle[app.packageName])
            if (result.plan != null) plans.add(result.plan)
            if (result.skipped != null) skipped.add(result.skipped)
        }
        return AllResult(plans, skipped)
    }

    data class ChainStep(
        val packageName: String,
        /** Absolute path of the packaged APK to install. */
        val apkPath: String,
        val resolvedVersionCode: Int,
    )

    data class ChainPlan(
        /** Steps in package-name order — one app is fully uninstalled
         * and reinstalled before the next starts. */
        val steps: List<ChainStep>,
        val skipped: List<Skipped>,
    )

    /**
     * Turn reinstall plans + the APKs the packaging jobs actually
     * produced into the ordered uninstall → install chain (same skip
     * rule as ChainedInstall: a plan whose packaging produced no APK
     * is skipped with a reason, never silently dropped, and the old
     * app is left untouched for it).
     */
    fun chain(
        plans: List<Plan>,
        /** APKs the packaging jobs produced: package name → APK path. */
        packagedApks: Map<String, String>,
    ): ChainPlan {
        val steps = ArrayList<ChainStep>()
        val skipped = ArrayList<Skipped>()
        for (plan in plans.sortedBy { it.packageName }) {
            val apkPath = packagedApks[plan.packageName]
            if (apkPath.isNullOrBlank()) {
                skipped.add(
                    Skipped(
                        plan.packageName,
                        "打包未产出 APK（任务失败、已取消或仍在运行），跳过重装，旧应用未动",
                    ),
                )
                continue
            }
            steps.add(
                ChainStep(
                    packageName = plan.packageName,
                    apkPath = apkPath,
                    resolvedVersionCode = plan.resolvedVersionCode,
                ),
            )
        }
        return ChainPlan(steps, skipped)
    }
}
