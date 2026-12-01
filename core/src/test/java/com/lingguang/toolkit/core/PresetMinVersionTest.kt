package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.jobs.PackagingPreset
import com.lingguang.toolkit.core.jobs.PresetDiff
import com.lingguang.toolkit.core.jobs.PresetIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Preset v2 part 2 (v1.9.0): minVersion is now ENFORCED — a preset
 * that needs a newer app than the one running is blocked by
 * default, and only the explicit [仍要导入] override lets it
 * through, with the override recorded in the result. The preset
 * diff dialog also shows the index entry's author + updated lines
 * at the top when present.
 */
class PresetMinVersionTest {

    private val entry = PresetIndex.IndexEntry(
        name = "新功能预设",
        url = "https://example.com/preset.json",
        minVersion = 12,
        author = "小穗时雪",
        updated = "2026-11-29",
    )

    @Test fun `compatible preset is allowed with no override`() {
        val r = PresetIndex.enforceMinVersion(entry, appVersionCode = 12)
        assertTrue(r.allowed)
        assertFalse(r.requiresOverride)
        assertFalse(r.overrideRecorded)
        assertNull(r.message)
        val r2 = PresetIndex.enforceMinVersion(entry, appVersionCode = 99)
        assertTrue(r2.allowed)
        assertFalse(r2.overrideRecorded)
    }

    @Test fun `too new preset is blocked by default`() {
        val r = PresetIndex.enforceMinVersion(entry, appVersionCode = 10)
        assertFalse(r.allowed)
        assertTrue(r.requiresOverride)
        assertFalse(r.overrideRecorded)
        assertNotNull(r.message)
        assertTrue(r.message!!.contains("v12"))
        assertTrue(r.message!!.contains("v10"))
    }

    @Test fun `explicit override lets it through and is recorded`() {
        val r = PresetIndex.enforceMinVersion(entry, appVersionCode = 10, userOverride = true)
        assertTrue(r.allowed)
        assertTrue(r.requiresOverride)
        assertTrue(r.overrideRecorded)
        assertNotNull(r.message)
    }

    @Test fun `diff shows author and updated at the top when present`() {
        val active = PackagingPreset("默认", 28, ApkPackager.Orientation.PORTRAIT)
        val incoming = PackagingPreset("新功能预设", 34, ApkPackager.Orientation.PORTRAIT)
        val diff = PresetDiff.diff(active, incoming, activeConcurrency = 8)
        val text = PresetDiff.formatText(
            activeName = active.name, incoming = incoming, diff = diff,
            incomingAuthor = entry.author, incomingUpdated = entry.updated,
        )
        val lines = text.lines()
        assertTrue(lines[0].contains("导入预设「新功能预设」"))
        assertTrue(lines[1].contains("作者：小穗时雪"))
        assertTrue(lines[2].contains("更新：2026-11-29"))
        assertTrue(text.contains("targetSdk：28 → 34"))
    }

    @Test fun `diff without author and updated is unchanged`() {
        val active = PackagingPreset("默认", 28, ApkPackager.Orientation.PORTRAIT)
        val incoming = PackagingPreset("新功能预设", 28, ApkPackager.Orientation.PORTRAIT)
        val diff = PresetDiff.diff(active, incoming, activeConcurrency = 8)
        val text = PresetDiff.formatText(active.name, incoming, diff)
        assertFalse(text.contains("作者："))
        assertFalse(text.contains("更新："))
        assertTrue(text.contains("与当前预设完全相同"))
    }
}
