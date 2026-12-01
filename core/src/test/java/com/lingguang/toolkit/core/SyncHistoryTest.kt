package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.SyncHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncHistoryTest {

    private fun event() = SyncHistory.Event(
        startedMillis = 1_764_000_000_000L,
        trigger = "auto",
        changes = listOf(
            SyncHistory.FileChange("bundles/a_1/index.html", "up", 1234L),
            SyncHistory.FileChange("presets.json", "down", 56L),
        ),
        merged = listOf("bundles/b_2/x.js"),
        deferredConflicts = listOf("bundles/c_3/y.css"),
        skippedDeletions = listOf("bundles/d_4/z.png"),
        ok = true,
        message = "已合并：上传 1 个文件，下载 1 个文件",
    )

    @Test fun `encode decode round-trips`() {
        val back = SyncHistory.decode(SyncHistory.encode(event()))!!
        assertEquals(event(), back)
    }

    @Test fun `decode rejects garbage`() {
        assertNull(SyncHistory.decode("not json"))
        assertNull(SyncHistory.decode("{}"))
    }

    @Test fun `summary line counts directions merges and deferred`() {
        val line = event().summaryLine()
        assertTrue(line.contains("上传 1"))
        assertTrue(line.contains("下载 1"))
        assertTrue(line.contains("合并 1"))
        assertTrue(line.contains("待处理冲突 1"))
        assertTrue(line.contains("未删除 1"))
        assertTrue(line.contains("自动"))
    }

    @Test fun `format text names every file and direction`() {
        val text = SyncHistory.formatText(event())
        assertTrue(text.contains("bundles/a_1/index.html"))
        assertTrue(text.contains("presets.json"))
        assertTrue(text.contains("bundles/b_2/x.js"))
        assertTrue(text.contains("bundles/c_3/y.css"))
        assertTrue(text.contains("bundles/d_4/z.png"))
    }

    @Test fun `format all text lists newest first order given`() {
        val text = SyncHistory.formatAllText(listOf(event(), event().copy(trigger = "manual")))
        assertTrue(text.contains("共 2 次"))
        assertTrue(text.contains("自动"))
        assertTrue(text.contains("手动"))
    }
}
