package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.UpdateAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateAllTest {

    private fun installed(pkg: String, code: Int, cert: Boolean = true) =
        UpdateAll.InstalledApp(pkg, code, cert)

    private fun bundle(pkg: String, code: Int, dir: String = "/bundles/$pkg") =
        UpdateAll.BundleRef(pkg, code, dir)

    @Test fun `newer bundle is planned with the bundle versionCode`() {
        val plan = UpdateAll.plan(
            listOf(installed("com.flashapp.a", 33)),
            listOf(bundle("com.flashapp.a", 35, "/bundles/a_35")),
        )
        assertEquals(1, plan.updates.size)
        val u = plan.updates[0]
        assertEquals("com.flashapp.a", u.packageName)
        assertEquals("/bundles/a_35", u.bundleDirPath)
        assertEquals(33, u.installedVersionCode)
        assertEquals(35, u.resolvedVersionCode)
        assertEquals("1.0.35", u.resolvedVersionName)
        assertTrue(plan.skipped.isEmpty())
    }

    @Test fun `up-to-date apps are skipped never repackaged`() {
        // Bundle equal to installed, and bundle LOWER than installed:
        // update-all does not re-package either (the installed+1 bump
        // is a manual single-update rule only).
        val plan = UpdateAll.plan(
            listOf(installed("com.flashapp.a", 33), installed("com.flashapp.b", 40)),
            listOf(bundle("com.flashapp.a", 33), bundle("com.flashapp.b", 30)),
        )
        assertTrue(plan.updates.isEmpty())
        assertEquals(2, plan.skipped.size)
        assertTrue(plan.skipped.all { it.reason.contains("已是最新") })
    }

    @Test fun `cert mismatch is skipped with the uninstall-first reason`() {
        val plan = UpdateAll.plan(
            listOf(installed("com.flashapp.a", 33, cert = false)),
            listOf(bundle("com.flashapp.a", 35)),
        )
        assertTrue(plan.updates.isEmpty())
        assertEquals(1, plan.skipped.size)
        assertTrue(plan.skipped[0].reason.contains("卸载"))
    }

    @Test fun `newest bundle wins when several versions exist`() {
        val plan = UpdateAll.plan(
            listOf(installed("com.flashapp.a", 33)),
            listOf(bundle("com.flashapp.a", 34, "/bundles/a_34"), bundle("com.flashapp.a", 36, "/bundles/a_36")),
        )
        assertEquals(1, plan.updates.size)
        assertEquals("/bundles/a_36", plan.updates[0].bundleDirPath)
        assertEquals(36, plan.updates[0].resolvedVersionCode)
    }

    @Test fun `installed app without a bundle is skipped`() {
        val plan = UpdateAll.plan(
            listOf(installed("com.flashapp.a", 33)),
            listOf(bundle("com.flashapp.b", 35)),
        )
        assertTrue(plan.updates.isEmpty())
        assertEquals("没有对应的 bundle", plan.skipped[0].reason)
    }

    @Test fun `mixed list plans only the due ones`() {
        val plan = UpdateAll.plan(
            listOf(
                installed("com.flashapp.a", 33),
                installed("com.flashapp.b", 33),
                installed("com.flashapp.c", 33, cert = false),
            ),
            listOf(bundle("com.flashapp.a", 34), bundle("com.flashapp.b", 33), bundle("com.flashapp.c", 40)),
        )
        assertEquals(listOf("com.flashapp.a"), plan.updates.map { it.packageName })
        assertEquals(2, plan.skipped.size)
    }
}
