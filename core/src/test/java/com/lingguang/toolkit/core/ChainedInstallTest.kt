package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.ChainedInstall
import com.lingguang.toolkit.core.library.UpdateAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChainedInstallTest {

    private fun update(pkg: String, code: Int = 33) = UpdateAll.UpdatePlan(
        packageName = pkg,
        bundleDirPath = "/bundles/$pkg",
        installedVersionCode = 32,
        resolvedVersionCode = code,
        resolvedVersionName = "1.0.$code",
    )

    @Test fun `chain is ordered by package name and keeps the apk path`() {
        val plan = ChainedInstall.plan(
            updates = listOf(update("com.flashapp.b"), update("com.flashapp.a")),
            packagedApks = mapOf(
                "com.flashapp.a" to "/out/a.apk",
                "com.flashapp.b" to "/out/b.apk",
            ),
        )
        assertEquals(
            listOf("com.flashapp.a", "com.flashapp.b"),
            plan.steps.map { it.packageName },
        )
        assertEquals("/out/a.apk", plan.steps[0].apkPath)
        assertEquals(33, plan.steps[0].resolvedVersionCode)
        assertTrue(plan.skipped.isEmpty())
    }

    @Test fun `an update with no apk is skipped with a reason, not dropped silently`() {
        val plan = ChainedInstall.plan(
            updates = listOf(update("com.flashapp.a"), update("com.flashapp.b")),
            packagedApks = mapOf("com.flashapp.a" to "/out/a.apk"),
        )
        assertEquals(listOf("com.flashapp.a"), plan.steps.map { it.packageName })
        assertEquals(listOf("com.flashapp.b"), plan.skipped.map { it.packageName })
        assertTrue(plan.skipped[0].reason.contains("打包未产出 APK"))
    }

    @Test fun `a blank apk path counts as no apk`() {
        val plan = ChainedInstall.plan(
            updates = listOf(update("com.flashapp.a")),
            packagedApks = mapOf("com.flashapp.a" to "  "),
        )
        assertTrue(plan.steps.isEmpty())
        assertEquals(1, plan.skipped.size)
    }

    @Test fun `an apk for a package with no update is ignored`() {
        val plan = ChainedInstall.plan(
            updates = listOf(update("com.flashapp.a")),
            packagedApks = mapOf(
                "com.flashapp.a" to "/out/a.apk",
                "com.flashapp.z" to "/out/z.apk",
            ),
        )
        assertEquals(listOf("com.flashapp.a"), plan.steps.map { it.packageName })
        assertTrue(plan.skipped.isEmpty())
    }

    @Test fun `empty plan means an empty chain`() {
        val plan = ChainedInstall.plan(emptyList(), emptyMap())
        assertTrue(plan.steps.isEmpty())
        assertTrue(plan.skipped.isEmpty())
    }
}
