package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.ScheduledBatchRunLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduledBatchRunLogTest {

    private fun sampleRecord() = ScheduledBatchRunLog.RunRecord(
        startedMillis = 1_764_000_000_000L,
        endedMillis = 1_764_000_045_000L,
        trigger = "scheduled",
        authorsChecked = listOf(
            ScheduledBatchRunLog.AuthorCheck("小穗时雪", listOf("新应用A", "新应用B")),
            ScheduledBatchRunLog.AuthorCheck("作者B", emptyList()),
            ScheduledBatchRunLog.AuthorCheck("作者C", emptyList(), error = "网络超时"),
        ),
        packaged = listOf("新应用A", "新应用B"),
        failed = listOf(ScheduledBatchRunLog.AppFailure("作者C 的应用", "作者主页拉取失败：网络超时")),
    )

    @Test fun `encode decode round-trips the whole record`() {
        val record = sampleRecord()
        val decoded = ScheduledBatchRunLog.decode(ScheduledBatchRunLog.encode(record))
        assertEquals(record, decoded)
    }

    @Test fun `decode rejects garbage`() {
        assertNull(ScheduledBatchRunLog.decode("not json"))
        assertNull(ScheduledBatchRunLog.decode("{}"))
    }

    @Test fun `summary line carries the right counts`() {
        val line = sampleRecord().summaryLine()
        assertTrue(line.contains("检查 3 位作者"))
        assertTrue(line.contains("2 个新应用"))
        assertTrue(line.contains("2 个已打包"))
        assertTrue(line.contains("1 个失败"))
        assertTrue(line.contains("用时 45 秒"))
        assertTrue(line.contains("定时"))
        // A manual run says 手动, and a 90-second run says 1 分 30 秒.
        val manual = sampleRecord().copy(trigger = "manual", endedMillis = 1_764_000_090_000L)
        assertTrue(manual.summaryLine().contains("手动"))
        assertTrue(manual.summaryLine().contains("用时 1 分 30 秒"))
    }

    @Test fun `empty run summary counts are zero`() {
        val record = ScheduledBatchRunLog.RunRecord(
            startedMillis = 1_764_000_000_000L,
            endedMillis = 1_764_000_001_000L,
            trigger = "manual",
            authorsChecked = emptyList(),
            packaged = emptyList(),
            failed = emptyList(),
        )
        val line = record.summaryLine()
        assertTrue(line.contains("检查 0 位作者"))
        assertTrue(line.contains("0 个新应用"))
        assertTrue(line.contains("0 个已打包"))
        assertTrue(line.contains("0 个失败"))
        assertEquals(record, ScheduledBatchRunLog.decode(ScheduledBatchRunLog.encode(record)))
    }

    @Test fun `formatted text names every author app and failure`() {
        val text = ScheduledBatchRunLog.formatText(sampleRecord())
        assertTrue(text.contains("小穗时雪"))
        assertTrue(text.contains("新应用A"))
        assertTrue(text.contains("作者C：检查失败——网络超时"))
        assertTrue(text.contains("作者C 的应用：作者主页拉取失败：网络超时"))
        assertTrue(text.contains("检查的作者（3 位）"))
        assertTrue(text.contains("已打包（2 个）"))
        assertTrue(text.contains("失败（1 个）"))
    }
}
