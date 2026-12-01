package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.UpdateFlow
import org.junit.Assert.assertEquals
import org.junit.Test

class UpdateFlowTest {

    @Test fun `not installed keeps the bundle version`() {
        val d = UpdateFlow.decide(33, null)
        assertEquals(UpdateFlow.Status.NOT_INSTALLED, d.status)
        assertEquals(33, d.resolvedVersionCode)
        assertEquals("1.0.33", d.resolvedVersionName)
        assertEquals(null, d.installedVersionCode)
    }

    @Test fun `bundle newer than installed is an update`() {
        val d = UpdateFlow.decide(33, 30)
        assertEquals(UpdateFlow.Status.UPDATE_AVAILABLE, d.status)
        assertEquals(33, d.resolvedVersionCode)
        assertEquals("1.0.33", d.resolvedVersionName)
    }

    @Test fun `same version is up to date and bumps past installed`() {
        // Installed 33, bundle 33: re-packaging must use 34 or the
        // installer rejects it (versionCode must be strictly higher).
        val d = UpdateFlow.decide(33, 33)
        assertEquals(UpdateFlow.Status.UP_TO_DATE, d.status)
        assertEquals(34, d.resolvedVersionCode)
        assertEquals("1.0.34", d.resolvedVersionName)
    }

    @Test fun `installed newer than bundle is up to date`() {
        val d = UpdateFlow.decide(33, 40)
        assertEquals(UpdateFlow.Status.UP_TO_DATE, d.status)
        assertEquals(41, d.resolvedVersionCode)
    }

    @Test fun `bundle version below 1 coerces to 1`() {
        val d = UpdateFlow.decide(0, null)
        assertEquals(1, d.resolvedVersionCode)
        assertEquals("1.0.1", d.resolvedVersionName)
    }
}
