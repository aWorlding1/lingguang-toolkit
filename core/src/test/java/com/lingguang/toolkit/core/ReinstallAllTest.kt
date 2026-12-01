package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.ReinstallPlan
import com.lingguang.toolkit.core.library.UpdateAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReinstallAllTest {

    private fun installed(pkg: String, code: Int, certMatches: Boolean) =
        UpdateAll.InstalledApp(pkg, code, certMatches)

    private fun bundle(pkg: String, code: Int) =
        UpdateAll.BundleRef(pkg, code, "/bundles/$pkg")

    @Test fun `planAll covers every cert-mismatch app and skips the rest`() {
        val result = ReinstallPlan.planAll(
            installed = listOf(
                installed("com.flashapp.a", 33, certMatches = false),
                installed("com.flashapp.b", 33, certMatches = false),
                installed("com.flashapp.c", 33, certMatches = true),
                installed("com.flashapp.d", 33, certMatches = false),
            ),
            bundles = listOf(
                bundle("com.flashapp.a", 35),
                bundle("com.flashapp.b", 30),
                bundle("com.flashapp.c", 35),
            ),
        )
        // a: mismatch + newer bundle; b: mismatch + stale bundle
        // (installed + 1); c: cert matches → plain update, not a
        // reinstall; d: mismatch but no bundle → skipped.
        assertEquals(listOf("com.flashapp.a", "com.flashapp.b"), result.plans.map { it.packageName })
        assertEquals(35, result.plans[0].resolvedVersionCode)
        assertEquals(34, result.plans[1].resolvedVersionCode)
        assertEquals(2, result.skipped.size)
        assertTrue(result.skipped.any { it.packageName == "com.flashapp.c" })
        assertTrue(result.skipped.any { it.packageName == "com.flashapp.d" })
    }

    @Test fun `planAll is empty when nothing mismatches`() {
        val result = ReinstallPlan.planAll(
            installed = listOf(installed("com.flashapp.a", 33, certMatches = true)),
            bundles = listOf(bundle("com.flashapp.a", 35)),
        )
        assertTrue(result.plans.isEmpty())
        assertEquals(1, result.skipped.size)
    }

    @Test fun `chain orders by package and skips missing APKs with a reason`() {
        val result = ReinstallPlan.planAll(
            installed = listOf(
                installed("com.flashapp.b", 33, certMatches = false),
                installed("com.flashapp.a", 33, certMatches = false),
            ),
            bundles = listOf(bundle("com.flashapp.a", 35), bundle("com.flashapp.b", 35)),
        )
        val chain = ReinstallPlan.chain(
            result.plans,
            mapOf("com.flashapp.a" to "/out/a.apk"),
        )
        assertEquals(listOf("com.flashapp.a"), chain.steps.map { it.packageName })
        assertEquals("/out/a.apk", chain.steps[0].apkPath)
        assertEquals(35, chain.steps[0].resolvedVersionCode)
        assertEquals(1, chain.skipped.size)
        assertEquals("com.flashapp.b", chain.skipped[0].packageName)
        assertTrue(chain.skipped[0].reason.contains("打包未产出 APK"))
    }

    @Test fun `chain with all APKs present covers every plan`() {
        val result = ReinstallPlan.planAll(
            installed = listOf(
                installed("com.flashapp.b", 33, certMatches = false),
                installed("com.flashapp.a", 33, certMatches = false),
            ),
            bundles = listOf(bundle("com.flashapp.a", 35), bundle("com.flashapp.b", 36)),
        )
        val chain = ReinstallPlan.chain(
            result.plans,
            mapOf("com.flashapp.a" to "/out/a.apk", "com.flashapp.b" to "/out/b.apk"),
        )
        // Deterministic package-name order, not input order.
        assertEquals(listOf("com.flashapp.a", "com.flashapp.b"), chain.steps.map { it.packageName })
        assertTrue(chain.skipped.isEmpty())
    }
}
