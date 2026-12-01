package com.lingguang.toolkit.core.apk

import java.io.File

/**
 * Per-APK verification (v1.9.0) — the three on-device checks from
 * SelfCheck (manifest / signature / alignment), runnable on ANY
 * packaged APK on demand, not just the one the self-check harness
 * just produced. The library screen's "验证这个包" action uses this:
 * pick a packaged APK, run the same checks the phone's packager
 * proves itself with, show the result in the row, share it as text.
 *
 * Pure JVM Kotlin (no Android APIs): [IntegrityCheck.verify] does
 * the manifest parse (AxmlDocument), the apksig signature check and
 * the zipalign walk, so this runs on the phone and in unit tests.
 * A file that is not an APK at all fails every check with a cause
 * instead of throwing — [verify] never throws.
 */
object ApkVerifier {

    data class Check(
        val name: String,
        val passed: Boolean,
        val detail: String,
    )

    data class Report(
        val apkName: String,
        val checks: List<Check>,
    ) {
        val ok: Boolean get() = checks.all { it.passed }
        val manifest: Check get() = checks[0]
        val signature: Check get() = checks[1]
        val alignment: Check get() = checks[2]

        /** Shareable Chinese report: one line per check + a conclusion. */
        fun formatText(): String = buildString {
            appendLine("灵光打包 · APK 验证报告：$apkName")
            for (c in checks) {
                appendLine("${if (c.passed) "✓" else "✗"} ${c.name}：${c.detail}")
            }
            appendLine(
                if (ok) "结论：验证全部通过，这个包的清单、签名、对齐都没问题。"
                else "结论：验证未通过，请看上面标 ✗ 的检查。"
            )
        }
    }

    /**
     * Verify [apk]. The expected values are optional: when given, the
     * manifest check also requires an exact match (the self-check
     * passes them; the library's on-demand check usually passes
     * none and just asks "is this a well-formed signed APK?").
     * [checkPermissions] additionally requires the permission set to
     * be exactly [ApkPackager.KEEP_PERMISSIONS] (the self-check's
     * rule — a packaged game needs exactly those four).
     */
    fun verify(
        apk: File,
        expectedPackage: String? = null,
        expectedVersionCode: Int? = null,
        expectedVersionName: String? = null,
        expectedTargetSdk: Int? = null,
        checkPermissions: Boolean = false,
    ): Report {
        val verified = runCatching { IntegrityCheck.verify(apk) }.getOrNull()
        // Not an APK at all (verify threw, or nothing could be read
        // from it): every check fails with the same cause instead of
        // throwing. "verify threw" is Signing.verify's marker for an
        // unreadable file — a real (if unsigned) APK still yields a
        // package name and a signature report.
        if (verified == null ||
            (verified.packageName == null && verified.signatureErrors.contains("verify threw"))
        ) {
            val dead = "读不到 APK（不是有效的 ZIP/APK 文件）"
            return Report(
                apkName = apk.name,
                checks = listOf(
                    Check("清单检查", false, dead),
                    Check("签名检查", false, dead),
                    Check("对齐检查", false, dead),
                ),
            )
        }
        val manifestCheck = run {
            val mismatches = ArrayList<String>()
            if (verified.packageName == null) mismatches.add("读不到包名")
            if (expectedPackage != null && verified.packageName != expectedPackage) {
                mismatches.add("包名 ${verified.packageName} ≠ $expectedPackage")
            }
            if (expectedVersionCode != null && verified.versionCode != expectedVersionCode) {
                mismatches.add("versionCode ${verified.versionCode} ≠ $expectedVersionCode")
            }
            if (expectedVersionName != null && verified.versionName != expectedVersionName) {
                mismatches.add("versionName ${verified.versionName} ≠ $expectedVersionName")
            }
            if (expectedTargetSdk != null && verified.targetSdk != expectedTargetSdk) {
                mismatches.add("targetSdk ${verified.targetSdk} ≠ $expectedTargetSdk")
            }
            if (checkPermissions && verified.permissions.toSet() != ApkPackager.KEEP_PERMISSIONS) {
                mismatches.add("权限 ${verified.permissions} ≠ ${ApkPackager.KEEP_PERMISSIONS.sorted()}")
            }
            if (mismatches.isEmpty()) {
                val perms = if (checkPermissions) {
                    "，权限恰好 4 个（${verified.permissions.sorted().joinToString("、")}）"
                } else {
                    "，权限 ${verified.permissions.size} 个"
                }
                Check(
                    "清单检查", true,
                    "包名 ${verified.packageName}，versionCode ${verified.versionCode}，" +
                        "versionName ${verified.versionName}，targetSdk ${verified.targetSdk}$perms",
                )
            } else {
                Check("清单检查", false, mismatches.joinToString("；"))
            }
        }
        val signatureCheck = if (verified.signatureVerified && verified.v1 && verified.v2 && verified.v3) {
            Check("签名检查", true, "签名验证通过（v1/v2/v3 均 true）")
        } else {
            val errs = verified.signatureErrors.takeIf { it.isNotEmpty() }?.joinToString("；") ?: ""
            Check(
                "签名检查", false,
                "签名验证失败（verified=${verified.signatureVerified}，v1=${verified.v1}，" +
                    "v2=${verified.v2}，v3=${verified.v3}${if (errs.isNotEmpty()) "：$errs" else ""}）",
            )
        }
        val alignmentCheck = if (verified.aligned) {
            Check("对齐检查", true, "zipalign 检查通过（全部 STORED 条目 4 字节对齐）")
        } else {
            Check("对齐检查", false, "对齐失败：${verified.alignmentErrors.joinToString("；")}")
        }
        return Report(apk.name, listOf(manifestCheck, signatureCheck, alignmentCheck))
    }
}
