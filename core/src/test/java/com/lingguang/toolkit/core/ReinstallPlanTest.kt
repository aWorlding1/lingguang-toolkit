package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.ReinstallPlan
import com.lingguang.toolkit.core.library.UpdateAll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReinstallPlanTest {

    private fun bundle(pkg: String, code: Int) =
        UpdateAll.BundleRef(pkg, code, "/bundles/$pkg")

    @Test fun `cert mismatch plans reinstall with bundle version when newer`() {
        val r = ReinstallPlan.plan("com.flashapp.meizhuangdian", 33, certMatches = false, bundle("com.flashapp.meizhuangdian", 35))
        assertNull(r.skipped)
        assertEquals("com.flashapp.meizhuangdian", r.plan!!.packageName)
        assertEquals(35, r.plan.resolvedVersionCode)
        assertEquals("1.0.35", r.plan.resolvedVersionName)
    }

    @Test fun `cert mismatch with stale bundle bumps past installed`() {
        // Bundle v30 < installed v33: reinstall still packages with
        // installed + 1 (same rule as a manual single update).
        val r = ReinstallPlan.plan("com.flashapp.meizhuangdian", 33, certMatches = false, bundle("com.flashapp.meizhuangdian", 30))
        assertNull(r.skipped)
        assertEquals(34, r.plan!!.resolvedVersionCode)
        assertEquals("1.0.34", r.plan.resolvedVersionName)
    }

    @Test fun `no bundle means no reinstall`() {
        val r = ReinstallPlan.plan("com.flashapp.meizhuangdian", 33, certMatches = false, bundle = null)
        assertNull(r.plan)
        assertTrue(r.skipped!!.reason.contains("没有对应的 bundle"))
    }

    @Test fun `matching cert means plain update not reinstall`() {
        val r = ReinstallPlan.plan("com.flashapp.meizhuangdian", 33, certMatches = true, bundle("com.flashapp.meizhuangdian", 35))
        assertNull(r.plan)
        assertTrue(r.skipped!!.reason.contains("直接更新即可"))
    }
}
