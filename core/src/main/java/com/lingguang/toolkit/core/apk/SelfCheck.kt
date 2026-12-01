package com.lingguang.toolkit.core.apk

import com.lingguang.toolkit.core.extract.HttpHeaders
import com.lingguang.toolkit.core.extract.LinkCleaner
import com.lingguang.toolkit.core.extract.WebappBridgeScan
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

/**
 * On-device verification harness (v1.8.0) — the "自检" screen.
 *
 * The user questioned whether the app really works on a real phone
 * (desktop verification ≠ on-device reality; v1.0.0's signing bug
 * proved the gap). This object lets the phone itself prove the
 * packager works, fully offline: it packages the embedded sample
 * bundle with the real template + signing path, then re-verifies the
 * produced APK the same way the desktop flow does (manifest /
 * signature / alignment), and finally exercises a PackageInstaller
 * session without ever installing anything.
 *
 * Pure JVM Kotlin (no Android APIs) so the nine steps are
 * unit-testable: the only Android touchpoint — the session dry run —
 * is injected as [installDryRun]. Every step is timed and catches
 * its own exceptions: a failure reports the exact cause
 * ("ClassName: message") and never crashes the run. A step whose
 * input does not exist because an earlier step failed is reported
 * as FAIL with "前一步失败，未执行" instead of being run.
 */
object SelfCheck {

    data class StepResult(
        val name: String,
        val passed: Boolean,
        val detail: String,
        val millis: Long,
    )

    data class DryRunResult(val ok: Boolean, val detail: String)

    data class Report(
        val steps: List<StepResult>,
        val apkSizeBytes: Long,
        val packageName: String?,
        val versionName: String?,
        /** v1.9.0: what was checked — "样例包" for the embedded sample, the bundle name for a real bundle. */
        val bundleLabel: String = "样例包",
    ) {
        val ok: Boolean get() = steps.all { it.passed }

        /** Shareable Chinese report: one line per step + a conclusion. */
        fun formatText(): String = buildString {
            appendLine("灵光打包 · 自检报告（$bundleLabel）")
            for (step in steps) {
                appendLine("${if (step.passed) "✓" else "✗"} ${step.name}（${step.millis} ms）：${step.detail}")
            }
            if (apkSizeBytes > 0) appendLine("APK 大小：$apkSizeBytes B")
            if (packageName != null) appendLine("包名：$packageName")
            if (versionName != null) appendLine("版本：$versionName")
            appendLine(
                if (ok) "结论：自检全部通过，打包链路在本机上可用。"
                else "结论：自检未通过，请看上面标 ✗ 的步骤（失败原因已列出）。"
            )
        }
    }

    /**
     * The recorded paste fixture for the link step (v1.10.0): the
     * exact 墨痕武道 share message the user pasted on the phone on
     * 2026-11-29 (v1.1.0 Bug A — the raw paste in the Referer header
     * crashed OkHttp). The step cleans it and rebuilds the Referer
     * from the id only, fully offline; no network is involved.
     */
    const val LINK_FIXTURE_TEXT =
        "复制此口令打开灵光👉或直接点击查看我在灵光圈发现的宝藏：\"墨痕武道\" " +
            "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319?sharemedium=others"
    const val EXPECTED_LINK_ID = "CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319"

    private const val NOT_RUN = "前一步失败，未执行"

    private fun fail(name: String, detail: String) = StepResult(name, false, detail, 0L)

    private fun timed(name: String, block: () -> Pair<Boolean, String>): StepResult {
        val start = System.nanoTime()
        return try {
            val (passed, detail) = block()
            StepResult(name, passed, detail, (System.nanoTime() - start) / 1_000_000)
        } catch (e: Exception) {
            StepResult(
                name, false,
                "${e.javaClass.simpleName}: ${e.message ?: "未知错误"}",
                (System.nanoTime() - start) / 1_000_000,
            )
        }
    }

    /**
     * Run the nine self-check steps.
     *
     * [installDryRun] is the Android-side session exercise (the app
     * passes SessionInstaller.dryRun); [signingKey] defaults to an
     * ephemeral key (tests) — the activity passes the REAL on-device
     * keystore key so the check proves the production signing path.
     *
     * v1.9.0: [bundleLabel] names the bundle under test — "样例包"
     * (the default, the embedded sample) or a real extracted
     * bundle's name. The steps are identical either way: the phone
     * packages a REAL bundle from the library with the embedded
     * template and verifies it, offline, with the real signing key.
     *
     * v1.10.0: two more steps. (0) 链接解析 runs FIRST and is
     * independent of the bundle: it cleans the recorded 墨痕武道
     * paste and rebuilds the Referer from the id only (the v1.1.0
     * Bug A path), fully offline; its failure is recorded but does
     * not abort the packaging steps. (6) 素材完整性 runs after the
     * alignment check: it reads the packaged APK's zip entries and
     * requires the webapp set to match the bundle exactly — every
     * shippable file present (nested assets/, media STORED), no
     * bookkeeping file shipped.
     */
    fun run(
        templateApk: File,
        bundleDir: File,
        workDir: File,
        installDryRun: (File) -> DryRunResult,
        packageName: String = "com.flashapp.selfcheck",
        versionCode: Int = 1,
        versionName: String = "1.0.1",
        appLabel: String = "自检样例",
        targetSdk: Int = 28,
        signingKey: Signing.SigningKey? = null,
        bundleLabel: String = "样例包",
    ): Report {
        workDir.mkdirs()
        val steps = ArrayList<StepResult>()
        val outApk = File(workDir, "selfcheck.apk")

        // (0) 链接解析 — independent of the bundle: the recorded
        // 墨痕武道 paste → clean → Referer, fully offline. A failure
        // here is recorded but does not abort the packaging steps
        // (they test a different path).
        val step0 = timed("链接解析") {
            val clean = LinkCleaner.clean(LINK_FIXTURE_TEXT)
            val referer = HttpHeaders.refererFor(LINK_FIXTURE_TEXT)
            val sanitized = HttpHeaders.sanitize(referer)
            val problems = ArrayList<String>()
            if (clean.kind != LinkCleaner.Kind.SINGLE) problems.add("类型 ${clean.kind} ≠ SINGLE")
            if (clean.id != EXPECTED_LINK_ID) problems.add("id ${clean.id} ≠ $EXPECTED_LINK_ID")
            if (clean.cleanUrl != "https://www.lingguang.com/share/$EXPECTED_LINK_ID") {
                problems.add("cleanUrl 不对：${clean.cleanUrl}")
            }
            if (referer != clean.cleanUrl) problems.add("Referer 不是清理后的 URL：$referer")
            if (sanitized != referer) problems.add("Referer 含非 ASCII，被 sanitize 改过")
            if (problems.isEmpty()) {
                true to "墨痕武道 → $EXPECTED_LINK_ID，Referer 已清理（纯 ASCII，无查询串）"
            } else {
                false to problems.joinToString("；")
            }
        }
        steps.add(step0)

        // (1) 样例包就绪 — v1.9.0: the step is named after the bundle
        // under test ("样例包就绪" for the sample, "<name>就绪" for a
        // real bundle); the check is the same (dir + index.html).
        val step1 = timed("${bundleLabel}就绪") {
            val index = File(bundleDir, "index.html")
            if (!bundleDir.isDirectory) false to "素材包目录不存在：$bundleDir"
            else if (!index.isFile) false to "素材包里没有 index.html"
            else true to "素材包就绪（${bundleDir.name}，index.html 存在）"
        }
        steps.add(step1)
        if (!step1.passed) {
            for (name in listOf("桥接检查", "打包", "清单检查", "签名检查", "对齐检查", "素材完整性", "安装会话演练")) {
                steps.add(fail(name, NOT_RUN))
            }
            return Report(steps, 0L, packageName, versionName, bundleLabel)
        }

        // (1b) 桥接检查 — v1.13.0: the source-built shell has no
        // `webapp` JS bridge, so a bundle that calls webapp.* would
        // ship a broken game. The step FAILS the bundle (named, with
        // the count and the first call sites) but does NOT abort the
        // packaging steps — those prove the pipeline, this proves the
        // game. Like the link step, its failure is recorded and the
        // run continues.
        val stepBridge = timed("桥接检查") {
            val scan = WebappBridgeScan.scan(bundleDir)
            if (!scan.hasRefs) {
                true to "素材包没有调用旧壳的 webapp 桥接（新壳无此桥接，打出来的游戏不受影响）"
            } else {
                false to (scan.warningLine() ?: "发现 webapp.* 调用")
            }
        }
        steps.add(stepBridge)

        // (2) 打包
        var packaged: ApkPackager.Result? = null
        val step2 = timed("打包") {
            val key = signingKey ?: Signing.generateEphemeralKey()
            packaged = ApkPackager.packageApk(
                templateApk,
                ApkPackager.Request(
                    packageName, versionCode, versionName, appLabel,
                    bundleDir, iconPng = null, targetSdk,
                    ApkPackager.Orientation.PORTRAIT,
                ),
                key, outApk, File(workDir, "pkgwork"),
            )
            val r = packaged!!
            val phases = r.phaseMillis.entries.joinToString("，") { "${it.key} ${it.value}ms" }
            true to "已打包：${outApk.length()} B，webapp ${r.webappFiles} 个文件（$phases）"
        }
        steps.add(step2)
        if (!step2.passed || packaged == null || !outApk.isFile) {
            for (name in listOf("清单检查", "签名检查", "对齐检查", "素材完整性", "安装会话演练")) {
                steps.add(fail(name, NOT_RUN))
            }
            return Report(steps, if (outApk.isFile) outApk.length() else 0L, packageName, versionName, bundleLabel)
        }

        // (3) 清单检查
        val verified = IntegrityCheck.verify(outApk)
        val step3 = timed("清单检查") {
            val mismatches = ArrayList<String>()
            if (verified.packageName != packageName) mismatches.add("包名 ${verified.packageName} ≠ $packageName")
            if (verified.versionCode != versionCode) mismatches.add("versionCode ${verified.versionCode} ≠ $versionCode")
            if (verified.versionName != versionName) mismatches.add("versionName ${verified.versionName} ≠ $versionName")
            if (verified.targetSdk != targetSdk) mismatches.add("targetSdk ${verified.targetSdk} ≠ $targetSdk")
            if (verified.permissions.toSet() != ApkPackager.KEEP_PERMISSIONS) {
                mismatches.add("权限 ${verified.permissions} ≠ ${ApkPackager.KEEP_PERMISSIONS.sorted()}")
            }
            if (mismatches.isEmpty()) {
                true to "包名 $packageName，versionCode $versionCode，versionName $versionName，" +
                    "targetSdk $targetSdk，权限恰好 4 个（${verified.permissions.sorted().joinToString("、")}）"
            } else {
                false to mismatches.joinToString("；")
            }
        }
        steps.add(step3)

        // (4) 签名检查
        val step4 = timed("签名检查") {
            if (verified.signatureVerified && verified.v1 && verified.v2 && verified.v3) {
                true to "签名验证通过（v1/v2/v3 均 true）"
            } else {
                val errs = verified.signatureErrors.takeIf { it.isNotEmpty() }?.joinToString("；") ?: ""
                false to "签名验证失败（verified=${verified.signatureVerified}，v1=${verified.v1}，" +
                    "v2=${verified.v2}，v3=${verified.v3}${if (errs.isNotEmpty()) "：$errs" else ""}）"
            }
        }
        steps.add(step4)

        // (5) 对齐检查
        val step5 = timed("对齐检查") {
            if (verified.aligned) true to "zipalign 检查通过（全部 STORED 条目 4 字节对齐）"
            else false to "对齐失败：${verified.alignmentErrors.joinToString("；")}"
        }
        steps.add(step5)

        // (6) 素材完整性 — read the packaged APK's zip entries and
        // require the webapp set to match the bundle exactly: every
        // shippable file present (nested assets/ included), no
        // bookkeeping file shipped (_meta.json, index-original.html,
        // start.sh, *.orig…), media stored uncompressed. This is
        // what the old 3-file sample could never prove: the
        // exclusion list and the STORED media path only exist in a
        // real-bundle-shaped fixture.
        val step6 = timed("素材完整性") {
            val expected = ApkPackager.collectBundleFiles(bundleDir)
                .map { "assets/webapp/${it.first}" }.toSet()
            val storedExts = ApkPackager.STORED_EXTS.map { it.removePrefix(".") }.toSet()
            val problems = ArrayList<String>()
            ZipFile(outApk).use { zf ->
                val entries = zf.entries().toList()
                val webapp = entries.filter { it.name.startsWith("assets/webapp/") }
                val actual = webapp.map { it.name }.toSet()
                val missing = expected - actual
                val extra = actual - expected
                if (missing.isNotEmpty()) {
                    problems.add("缺失 ${missing.size} 个：${missing.sorted().take(5).joinToString("、")}")
                }
                if (extra.isNotEmpty()) {
                    problems.add("多出 ${extra.size} 个：${extra.sorted().take(5).joinToString("、")}")
                }
                val mediaNotStored = webapp.filter {
                    val ext = it.name.substringAfterLast('.', "").lowercase()
                    ext in storedExts && it.method != ZipEntry.STORED
                }
                if (mediaNotStored.isNotEmpty()) {
                    problems.add("媒体未用 STORED：${mediaNotStored.map { it.name }.take(5).joinToString("、")}")
                }
            }
            if (problems.isEmpty()) {
                true to "素材 ${expected.size} 个文件全在（嵌套 assets/、媒体 STORED），记账文件一个没进包"
            } else {
                false to problems.joinToString("；")
            }
        }
        steps.add(step6)

        // (7) 安装会话演练
        val step7 = timed("安装会话演练") {
            val r = installDryRun(outApk)
            r.ok to r.detail
        }
        steps.add(step7)

        return Report(steps, outApk.length(), packageName, versionName, bundleLabel)
    }
}
