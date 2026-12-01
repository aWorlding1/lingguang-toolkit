package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.jobs.PackagingPreset
import com.lingguang.toolkit.core.jobs.PresetDiff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetDiffTest {

    private val active = PackagingPreset("默认", 28, ApkPackager.Orientation.PORTRAIT)

    @Test fun `identical presets have no changes`() {
        val d = PresetDiff.diff(active, active.copy(name = "默认"), activeConcurrency = 8)
        assertFalse(d.hasChanges)
        assertEquals(0, d.changedCount)
        assertTrue(d.fields.all { it.line().contains("相同") })
    }

    @Test fun `each changed field is marked with old to new`() {
        val incoming = PackagingPreset(
            "横屏大屏", 34, ApkPackager.Orientation.LANDSCAPE,
            iconChoice = "NONE", packagePrefix = "com.example",
        )
        val d = PresetDiff.diff(active, incoming, activeConcurrency = 8)
        assertTrue(d.hasChanges)
        assertEquals(4, d.changedCount)
        val byField = d.fields.associateBy { it.field }
        assertEquals("targetSdk：28 → 34", byField["targetSdk"]!!.line())
        assertEquals("方向：竖屏 → 横屏", byField["方向"]!!.line())
        assertEquals("图标：COVER → NONE", byField["图标"]!!.line())
        assertEquals("包名前缀：com.flashapp → com.example", byField["包名前缀"]!!.line())
        // Imported presets carry no concurrency: unchanged, kept —
        // the field records "保持当前（8）" as its new text while the
        // rendered line reads 相同.
        assertFalse(byField["下载并发"]!!.changed)
        assertEquals("保持当前（8）", byField["下载并发"]!!.newText)
        assertTrue(byField["下载并发"]!!.line().contains("相同"))
    }

    @Test fun `incoming gallery concurrency is a change when different`() {
        val incoming = active.copy(name = "极速")
        val d = PresetDiff.diff(active, incoming, activeConcurrency = 8, incomingConcurrency = 16)
        assertTrue(d.hasChanges)
        assertEquals(1, d.changedCount)
        assertEquals("下载并发：8 → 16", d.fields.first { it.field == "下载并发" }.line())
    }

    @Test fun `formatText lists every field and the no-change note`() {
        val d = PresetDiff.diff(active, active.copy(name = "默认"), activeConcurrency = 8)
        val text = PresetDiff.formatText("默认", active.copy(name = "默认"), d)
        assertTrue(text.contains("导入预设「默认」"))
        assertTrue(text.contains("完全相同"))
        val changed = PresetDiff.diff(active, active.copy(name = "x", targetSdk = 34), activeConcurrency = 8)
        assertTrue(PresetDiff.formatText("默认", active.copy(name = "x", targetSdk = 34), changed).contains("targetSdk：28 → 34"))
    }
}
