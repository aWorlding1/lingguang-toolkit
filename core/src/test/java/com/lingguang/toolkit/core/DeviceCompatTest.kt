package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.compat.DeviceCompat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCompatTest {

    @Test
    fun `api 25 is bad, api 27 warns, api 34 is ok`() {
        assertEquals(DeviceCompat.Verdict.BAD,
            DeviceCompat.evaluate(25, "120.0.0.0", 360f, 420).checks[0].verdict)
        assertEquals(DeviceCompat.Verdict.WARN,
            DeviceCompat.evaluate(27, "120.0.0.0", 360f, 420).checks[0].verdict)
        assertEquals(DeviceCompat.Verdict.OK,
            DeviceCompat.evaluate(34, "120.0.0.0", 360f, 420).checks[0].verdict)
    }

    @Test
    fun `missing webview is bad, old webview warns with update advice`() {
        val missing = DeviceCompat.evaluate(34, null, 360f, 420)
        assertEquals(DeviceCompat.Verdict.BAD, missing.checks[1].verdict)
        assertEquals(DeviceCompat.Verdict.BAD, missing.worst)
        val old = DeviceCompat.evaluate(34, "80.0.3987.99", 360f, 420)
        assertEquals(DeviceCompat.Verdict.WARN, old.checks[1].verdict)
        assertTrue(old.checks[1].advice.contains("更新"))
        assertTrue(old.preflightWarning!!.contains("WebView"))
    }

    @Test
    fun `new webview and phone screen are all ok`() {
        val report = DeviceCompat.evaluate(34, "120.0.6099.43", 360f, 420)
        assertEquals(DeviceCompat.Verdict.OK, report.worst)
        assertTrue(report.preflightWarning == null)
    }

    @Test
    fun `wide screen warns about android 16 ignoring orientation`() {
        val report = DeviceCompat.evaluate(36, "130.0.0.0", 800f, 320)
        assertTrue(report.checks[2].advice.contains("600dp"))
    }

    @Test
    fun `all-files policy branches on api 30`() {
        assertTrue(DeviceCompat.AllFilesAccess.usesManageAllFiles(30))
        assertTrue(DeviceCompat.AllFilesAccess.usesManageAllFiles(34))
        assertEquals(emptyList<String>(), DeviceCompat.AllFilesAccess.legacyPermissions(30))
        assertEquals(
            listOf(
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE",
            ),
            DeviceCompat.AllFilesAccess.legacyPermissions(29),
        )
        assertTrue(DeviceCompat.AllFilesAccess.needsSafFallback(33, false))
        assertTrue(!DeviceCompat.AllFilesAccess.needsSafFallback(33, true))
        assertTrue(!DeviceCompat.AllFilesAccess.needsSafFallback(29, false))
    }

    // ------------------------------------------------------- v1.12.0: grant flow

    @Test
    fun `grant intent construction branches on api 30`() {
        assertEquals(
            "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION",
            DeviceCompat.AllFilesAccess.grantAction(30),
        )
        assertEquals(
            "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION",
            DeviceCompat.AllFilesAccess.grantAction(34),
        )
        assertEquals(null, DeviceCompat.AllFilesAccess.grantAction(29))
        assertEquals(
            "package:com.lingguang.toolkit",
            DeviceCompat.AllFilesAccess.grantDataUri("com.lingguang.toolkit"),
        )
    }

    @Test
    fun `pre-extraction gate only fires for shared downloads without the grant`() {
        // Downloads output, grant missing: prompt first.
        assertTrue(DeviceCompat.AllFilesAccess.outputNeedsGrant(true, false))
        // Granted: no gate.
        assertTrue(!DeviceCompat.AllFilesAccess.outputNeedsGrant(true, true))
        // Private output never needs the grant (extract writes there).
        assertTrue(!DeviceCompat.AllFilesAccess.outputNeedsGrant(false, false))
    }

    @Test
    fun `pre-extraction gate fires below api 30 too`() {
        // v1.13.0: the v1.12.0 API-30 floor was a real gap — below 30
        // the "grant" is the legacy READ/WRITE runtime permissions,
        // and publish() throws the typed exception there too when
        // they are missing, so the gate must fire or the job still
        // fails halfway on Android 8–10.
        assertTrue(DeviceCompat.AllFilesAccess.outputNeedsGrant(true, false))
    }

    @Test
    fun `first-run prompt shows once until granted`() {
        assertTrue(DeviceCompat.AllFilesAccess.shouldShowFirstRunPrompt(false, false))
        assertTrue(!DeviceCompat.AllFilesAccess.shouldShowFirstRunPrompt(false, true))
        assertTrue(!DeviceCompat.AllFilesAccess.shouldShowFirstRunPrompt(true, false))
    }

    @Test
    fun `permission errors are recognised by marker in message or type`() {
        assertTrue(
            DeviceCompat.AllFilesAccess.isPermissionError(
                "未授予全部文件访问权限，无法写入下载目录",
            ),
        )
        // A job record's "SimpleName: message" error string survives.
        assertTrue(
            DeviceCompat.AllFilesAccess.isPermissionError(
                "AllFilesAccessException: 未授予全部文件访问权限，无法写入下载目录",
            ),
        )
        assertTrue(!DeviceCompat.AllFilesAccess.isPermissionError("提取失败：HTTP 404"))
        assertTrue(!DeviceCompat.AllFilesAccess.isPermissionError(null as String?))
        assertTrue(
            DeviceCompat.AllFilesAccess.isPermissionError(
                com.lingguang.toolkit.core.compat.AllFilesAccessException("x"),
            ),
        )
        assertTrue(
            !DeviceCompat.AllFilesAccess.isPermissionError(
                IllegalStateException("bundle 缺少 _meta.json"),
            ),
        )
    }
}
