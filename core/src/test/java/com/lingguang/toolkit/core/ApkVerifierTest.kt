package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.ApkVerifier
import com.lingguang.toolkit.core.apk.Signing
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Per-APK verification (v1.9.0): ApkVerifier runs the manifest /
 * signature / alignment checks on ANY packaged APK on demand — the
 * library screen's "验证这个包" action. The fixture is the real
 * 美妆店 bundle packaged with the embedded SQ template (same
 * resources SelfCheckTest uses).
 */
class ApkVerifierTest {

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    private fun templateAsset(name: String): File {
        val candidates = listOf(
            System.getenv("TEMPLATE_ASSETS_DIR")?.let { File(it, name) },
            File("../app/src/main/assets", name),
            File("app/src/main/assets", name),
            File(System.getProperty("user.dir"), "../app/src/main/assets/$name"),
        ).filterNotNull()
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("template asset not found: $name")
    }

    private fun packagedApk(): File {
        val workDir = File("build/apkverifier-work").apply { deleteRecursively(); mkdirs() }
        val outApk = File(workDir, "meizhuangdian.apk")
        ApkPackager.packageApk(
            templateAsset("template-sq.apk"),
            ApkPackager.Request(
                "com.flashapp.meizhuangdian", 33, "1.0.33", "美妆店模拟器",
                resource("bundle-meizhuangdian"), iconPng = null, 28,
                ApkPackager.Orientation.PORTRAIT,
            ),
            Signing.generateEphemeralKey(), outApk, File(workDir, "pkgwork"),
        )
        return outApk
    }

    @Test fun `packaged fixture verifies with no expectations`() {
        val report = ApkVerifier.verify(packagedApk())
        assertTrue("report should pass: ${report.formatText()}", report.ok)
        assertEquals(listOf("清单检查", "签名检查", "对齐检查"), report.checks.map { it.name })
        assertTrue(report.checks.all { it.passed })
        assertTrue(report.manifest.detail.contains("com.flashapp.meizhuangdian"))
        assertTrue(report.signature.detail.contains("v1/v2/v3"))
        assertTrue(report.formatText().contains("验证全部通过"))
    }

    @Test fun `expected values match`() {
        val report = ApkVerifier.verify(
            packagedApk(),
            expectedPackage = "com.flashapp.meizhuangdian",
            expectedVersionCode = 33,
            expectedVersionName = "1.0.33",
            expectedTargetSdk = 28,
            checkPermissions = true,
        )
        assertTrue("report should pass: ${report.formatText()}", report.ok)
        assertTrue(report.manifest.detail.contains("权限恰好 4 个"))
    }

    @Test fun `wrong expected package fails only the manifest check`() {
        val report = ApkVerifier.verify(packagedApk(), expectedPackage = "com.flashapp.other")
        assertFalse(report.ok)
        assertFalse(report.manifest.passed)
        assertTrue(report.manifest.detail.contains("≠ com.flashapp.other"))
        assertTrue(report.signature.passed)
        assertTrue(report.alignment.passed)
        assertTrue(report.formatText().contains("验证未通过"))
    }

    @Test fun `a non apk file fails all three checks without throwing`() {
        val junk = File("build/apkverifier-junk.txt").apply {
            parentFile.mkdirs()
            writeText("this is not an apk", Charsets.UTF_8)
        }
        val report = ApkVerifier.verify(junk)
        assertFalse(report.ok)
        assertEquals(3, report.checks.size)
        assertTrue(report.checks.all { !it.passed })
        assertTrue(report.manifest.detail.contains("读不到 APK"))
    }
}
