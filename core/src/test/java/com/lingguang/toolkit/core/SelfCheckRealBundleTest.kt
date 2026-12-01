package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.SelfCheck
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Self-check expansion (v1.9.0): the harness runs against a REAL
 * extracted bundle, not just the embedded sample — the same nine
 * steps, the same template + signing path, only the bundle and the
 * label change. The fixture here is the real 美妆店 bundle (a
 * genuine extracted bundle from the test resources), run with its
 * real package name / version.
 */
class SelfCheckRealBundleTest {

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

    @Test fun `real bundle passes all six steps and is named in the report`() {
        val workDir = File("build/selfcheck-real-work").apply { deleteRecursively(); mkdirs() }
        val report = SelfCheck.run(
            templateApk = templateAsset("template-sq.apk"),
            bundleDir = resource("bundle-meizhuangdian"),
            workDir = workDir,
            installDryRun = {
                SelfCheck.DryRunResult(true, "会话 #7 已创建，写入 123456 B，已放弃（未安装）")
            },
            packageName = "com.flashapp.meizhuangdian",
            versionCode = 33,
            versionName = "1.0.33",
            appLabel = "美妆店模拟器",
            targetSdk = 28,
            bundleLabel = "美妆店模拟器",
        )
        assertTrue("report should pass: ${report.formatText()}", report.ok)
        assertEquals("美妆店模拟器", report.bundleLabel)
        assertEquals("链接解析", report.steps[0].name)
        assertEquals("美妆店模拟器就绪", report.steps[1].name)
        assertTrue(report.steps[1].passed)
        assertEquals(
            listOf("链接解析", "美妆店模拟器就绪", "桥接检查", "打包", "清单检查", "签名检查", "对齐检查", "素材完整性", "安装会话演练"),
            report.steps.map { it.name },
        )
        assertTrue(report.formatText().contains("自检报告（美妆店模拟器）"))
        assertTrue(report.formatText().contains("结论：自检全部通过"))
    }

    @Test fun `sample default label is unchanged`() {
        val workDir = File("build/selfcheck-real-sample-work").apply { deleteRecursively(); mkdirs() }
        val report = SelfCheck.run(
            templateApk = templateAsset("template-sq.apk"),
            bundleDir = resource("bundle-meizhuangdian"),
            workDir = workDir,
            installDryRun = { SelfCheck.DryRunResult(true, "ok") },
        )
        assertEquals("样例包", report.bundleLabel)
        assertEquals("链接解析", report.steps[0].name)
        assertEquals("样例包就绪", report.steps[1].name)
        assertTrue(report.ok)
    }
}
