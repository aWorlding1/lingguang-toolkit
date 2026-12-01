package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.SelfCheck
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * On-device verification harness (v1.8.0): the eight self-check
 * steps against the real 美妆店 bundle + the embedded SQ template —
 * the same resources MultiTargetTest uses. The Android-side session
 * dry run is faked (the real one lives in SessionInstaller and
 * cannot run on the JVM).
 *
 * v1.10.0: step (0) 链接解析 (the recorded 墨痕武道 paste, offline)
 * and step (6) 素材完整性 (packaged webapp set == bundle set).
 * v1.13.0: step (1b) 桥接检查 (the bundle must not call the old
 * shell's `webapp` JS bridge, which the source-built shell omits).
 */
class SelfCheckTest {

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    /** The embedded template variants live in app/src/main/assets/. */
    private fun templateAsset(name: String): File {
        val candidates = listOf(
            System.getenv("TEMPLATE_ASSETS_DIR")?.let { File(it, name) },
            File("../app/src/main/assets", name),
            File("app/src/main/assets", name),
            File(System.getProperty("user.dir"), "../app/src/main/assets/$name"),
        ).filterNotNull()
        val found = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("template asset not found: $name (tried $candidates)")
        return found
    }

    private fun runSelfCheck(
        bundleDir: File,
        dryRun: (File) -> SelfCheck.DryRunResult,
    ): SelfCheck.Report {
        val workDir = File("build/selfcheck-work").apply { deleteRecursively(); mkdirs() }
        return SelfCheck.run(
            templateApk = templateAsset("template-sq.apk"),
            bundleDir = bundleDir,
            workDir = workDir,
            installDryRun = dryRun,
            packageName = "com.flashapp.meizhuangdian",
            versionCode = 33,
            versionName = "1.0.33",
            appLabel = "美妆店模拟器",
            targetSdk = 28,
        )
    }

    @Test fun `fake dry run ok all nine steps pass`() {
        val report = runSelfCheck(resource("bundle-meizhuangdian")) {
            SelfCheck.DryRunResult(true, "会话 #7 已创建，写入 123456 B，已放弃（未安装）")
        }
        assertTrue("report should pass: ${report.formatText()}", report.ok)
        assertEquals(
            listOf("链接解析", "样例包就绪", "桥接检查", "打包", "清单检查", "签名检查", "对齐检查", "素材完整性", "安装会话演练"),
            report.steps.map { it.name },
        )
        assertTrue(report.steps.all { it.passed })
        assertEquals("com.flashapp.meizhuangdian", report.packageName)
        assertEquals("1.0.33", report.versionName)
        assertTrue("apk size must be > 0", report.apkSizeBytes > 0)
        assertTrue(report.steps[2].detail.contains("webapp"))
        assertTrue(report.formatText().contains("结论：自检全部通过"))
    }

    @Test fun `link step cleans the recorded mohendaowu paste offline`() {
        val report = runSelfCheck(resource("bundle-meizhuangdian")) {
            SelfCheck.DryRunResult(true, "ok")
        }
        val link = report.steps[0]
        assertEquals("链接解析", link.name)
        assertTrue(link.passed)
        assertTrue(link.detail.contains(SelfCheck.EXPECTED_LINK_ID))
    }

    @Test fun `material step proves the real bundle ships whole and clean`() {
        val report = runSelfCheck(resource("bundle-meizhuangdian")) {
            SelfCheck.DryRunResult(true, "ok")
        }
        // v1.13.0: 素材完整性 moved to index 7 (桥接检查 is index 2).
        val material = report.steps[7]
        assertEquals("素材完整性", material.name)
        assertTrue("material step should pass: ${material.detail}", material.passed)
        // Real 美妆店 fixture: 31 files, 9 bookkeeping/.orig
        // excluded → 22 shippable.
        assertTrue(material.detail.contains("22 个文件"))
    }

    @Test fun `enriched sample fixture passes all nine steps`() {
        // The embedded sample (app/src/main/assets/selfcheck) must
        // mirror a real bundle: nested assets/, media, icons, and
        // the bookkeeping files that must NOT ship. Resolve it the
        // same way templateAsset does — one fixture, no copy.
        val sampleDir = listOf(
            File("../app/src/main/assets/selfcheck"),
            File("app/src/main/assets/selfcheck"),
            File(System.getProperty("user.dir"), "../app/src/main/assets/selfcheck"),
        ).firstOrNull { it.isDirectory }
            ?: throw AssertionError("sample fixture not found")
        val workDir = File("build/selfcheck-sample-work").apply { deleteRecursively(); mkdirs() }
        val report = SelfCheck.run(
            templateApk = templateAsset("template-sq.apk"),
            bundleDir = sampleDir,
            workDir = workDir,
            installDryRun = { SelfCheck.DryRunResult(true, "ok") },
            packageName = "com.flashapp.selfcheck",
            versionCode = 1,
            versionName = "1.0.1",
            appLabel = "自检样例",
            targetSdk = 28,
        )
        assertTrue("sample report should pass: ${report.formatText()}", report.ok)
        assertEquals(9, report.steps.size)
        val material = report.steps[7]
        assertTrue("material step should pass: ${material.detail}", material.passed)
        // Sample fixture: 21 files, 9 bookkeeping/.orig excluded
        // → 12 shippable.
        assertTrue(material.detail.contains("12 个文件"))
    }

    @Test fun `failed dry run fails only step eight`() {
        val report = runSelfCheck(resource("bundle-meizhuangdian")) {
            SelfCheck.DryRunResult(false, "SecurityException: no session")
        }
        assertFalse(report.ok)
        assertTrue(report.steps.subList(0, 8).all { it.passed })
        val step8 = report.steps[8]
        assertEquals("安装会话演练", step8.name)
        assertFalse(step8.passed)
        assertTrue(step8.detail.contains("SecurityException: no session"))
        assertTrue(report.formatText().contains("结论：自检未通过"))
    }

    @Test fun `bundle calling webapp bridge fails the bridge step but packaging still runs`() {
        val bundle = File("build/selfcheck-webapp-bundle").apply {
            deleteRecursively(); mkdirs()
        }
        File(bundle, "index.html").writeText(
            """<html><body><script>webapp.notify("hi");</script></body></html>""",
            Charsets.UTF_8,
        )
        File(bundle, "app.js").writeText(
            "webapp.fetch(\"/api\");\n",
            Charsets.UTF_8,
        )
        val report = runSelfCheck(bundle) {
            SelfCheck.DryRunResult(true, "ok")
        }
        assertFalse("report must fail on the bridge step: ${report.formatText()}", report.ok)
        val bridge = report.steps[2]
        assertEquals("桥接检查", bridge.name)
        assertFalse(bridge.passed)
        assertTrue(bridge.detail.contains("2 处"))
        assertTrue(bridge.detail.contains("app.js:1"))
        assertTrue(bridge.detail.contains("index.html:1"))
        // The packaging steps still ran (they prove the pipeline;
        // the bridge step proves the game) and passed.
        assertTrue(report.steps[3].passed)
        assertTrue(report.steps[4].passed)
        assertTrue(report.steps[5].passed)
        assertTrue(report.steps[6].passed)
        assertTrue(report.steps[7].passed)
        assertTrue(report.steps[8].passed)
        assertTrue(report.apkSizeBytes > 0)
    }

    @Test fun `bundle without index html fails step one and skips the rest`() {
        val emptyDir = File("build/selfcheck-empty-bundle").apply {
            deleteRecursively(); mkdirs()
        }
        val report = runSelfCheck(emptyDir) {
            SelfCheck.DryRunResult(true, "should never be called")
        }
        assertFalse(report.ok)
        // The link step is independent of the bundle: it still runs
        // (and passes) on an empty dir.
        assertEquals("链接解析", report.steps[0].name)
        assertTrue(report.steps[0].passed)
        assertEquals("样例包就绪", report.steps[1].name)
        assertFalse(report.steps[1].passed)
        assertTrue(report.steps[1].detail.contains("index.html"))
        for (step in report.steps.subList(2, 9)) {
            assertFalse(step.passed)
            assertEquals("前一步失败，未执行", step.detail)
        }
        assertEquals(0L, report.apkSizeBytes)
    }
}
