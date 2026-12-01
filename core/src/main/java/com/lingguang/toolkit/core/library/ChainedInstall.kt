package com.lingguang.toolkit.core.library

/**
 * Chained install for "更新全部并安装" (v1.5.0) — pure planning, no
 * Android APIs, so the rule is unit-testable. The library's update-all
 * flow packages every due update (core UpdateAll.plan, same package +
 * same key); this object turns the plan + the APKs the packaging jobs
 * actually produced into the ordered install chain the activity runs:
 * one install intent at a time, each returning before the next starts.
 *
 * Skip rules (never silently dropped — every skip lands in [skipped]
 * with a reason, and the end summary reports it):
 * - an update whose packaging produced no APK (job failed, was
 *   cancelled, or is still running) is skipped — there is nothing to
 *   install;
 * - a package with no update in the plan is never in the chain
 *   (cert-mismatch and up-to-date apps are already excluded by
 *   UpdateAll.plan, so they never reach here).
 *
 * Order is deterministic (package name) so the chain is the same every
 * run and the summary can name each step.
 */
object ChainedInstall {

    data class InstallStep(
        val packageName: String,
        /** Absolute path of the packaged APK to install. */
        val apkPath: String,
        val resolvedVersionCode: Int,
    )

    data class Skipped(
        val packageName: String,
        val reason: String,
    )

    data class Plan(
        val steps: List<InstallStep>,
        val skipped: List<Skipped>,
    )

    fun plan(
        updates: List<UpdateAll.UpdatePlan>,
        /** APKs the packaging jobs produced: package name → APK path. */
        packagedApks: Map<String, String>,
    ): Plan {
        val steps = ArrayList<InstallStep>()
        val skipped = ArrayList<Skipped>()
        for (update in updates.sortedBy { it.packageName }) {
            val apkPath = packagedApks[update.packageName]
            if (apkPath.isNullOrBlank()) {
                skipped.add(
                    Skipped(
                        update.packageName,
                        "打包未产出 APK（任务失败、已取消或仍在运行），跳过安装",
                    ),
                )
                continue
            }
            steps.add(
                InstallStep(
                    packageName = update.packageName,
                    apkPath = apkPath,
                    resolvedVersionCode = update.resolvedVersionCode,
                ),
            )
        }
        return Plan(steps, skipped)
    }
}
