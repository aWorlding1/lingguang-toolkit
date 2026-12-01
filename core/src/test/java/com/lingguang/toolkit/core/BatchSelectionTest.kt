package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.BatchLinks
import com.lingguang.toolkit.core.extract.BatchSelection
import com.lingguang.toolkit.core.extract.LinkCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Batch-selection UI logic (v1.12.0) — the parser path through the
 * new batch screen, on top of [BatchLinks]: rows, defaults, toggles,
 * and what 批量提取 actually enqueues. Fixtures are realistic pastes,
 * including the recorded 墨痕武道 share message.
 */
class BatchSelectionTest {

    /** The recorded 墨痕武道 paste (LinkCleaner.kt doc + user 2026-11-29). */
    private val mohenPaste =
        "复制此口令打开灵光👉或直接点击查看我在灵光圈发现的宝藏：\"墨痕武道\" " +
            "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319?sharemedium=others"

    private val profileUrl =
        "https://www.lingguang.com/share/USER_PROFILE-b483d1e2-0000-4000-8000-000000000001?sharemedium=others"

    private val url2 =
        "https://www.lingguang.com/share/CONTENT-00190400-0000-4000-8000-000000000001"

    @Test
    fun `mohen paste mixed with a profile link gives two selected rows`() {
        val rows = BatchSelection.rowsFor(BatchLinks.parse("$mohenPaste\n\n$profileUrl"))
        assertEquals(2, rows.size)
        // The share message's quoted app name is the row title.
        assertEquals("墨痕武道", rows[0].displayName)
        assertEquals("分享链接", rows[0].kindLabel)
        assertTrue(rows[0].selected)
        assertFalse(rows[0].isProfile)
        assertEquals(
            "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319",
            rows[0].link!!.cleanUrl,
        )
        assertEquals(LinkCleaner.Kind.SINGLE, rows[0].link!!.kind)
        // The profile link is its own row — selected, but never enqueued.
        assertTrue(rows[1].isProfile)
        assertEquals("作者主页", rows[1].kindLabel)
        assertTrue(rows[1].selected)
        assertEquals(LinkCleaner.Kind.PROFILE, rows[1].link!!.kind)
        // 批量提取 enqueues only the single link.
        assertEquals(1, BatchSelection.selectedSingleLinks(rows).size)
        assertEquals(1, BatchSelection.selectedProfileLinks(rows).size)
    }

    @Test
    fun `duplicate links collapse to one row`() {
        val rows = BatchSelection.rowsFor(
            BatchLinks.parse("$mohenPaste\n\n$mohenPaste\n\n$url2\n$url2"),
        )
        assertEquals(2, rows.size)
        assertEquals("墨痕武道", rows[0].displayName)
        assertEquals(2, BatchSelection.selectedSingleLinks(rows).size)
    }

    @Test
    fun `garbage lines are reported as unparseable rows never silently dropped`() {
        val rows = BatchSelection.rowsFor(
            BatchLinks.parse("$mohenPaste\n\n今天天气真好\n\n$url2\n\n随手记一句"),
        )
        assertEquals(4, rows.size)
        val bad = rows.filter { it.isBad }
        assertEquals(2, bad.size)
        assertEquals("无法识别", bad[0].kindLabel)
        assertEquals("今天天气真好", bad[0].displayName)
        assertEquals("今天天气真好", bad[0].detailLine)
        assertEquals("随手记一句", bad[1].displayName)
        // Bad rows are not selectable and never enqueued.
        assertFalse(bad[0].selectable)
        assertFalse(bad[0].selected)
        assertEquals(2, BatchSelection.selectedSingleLinks(rows).size)
        // Toggling a bad row is a no-op.
        assertEquals(rows, BatchSelection.toggle(rows, rows.indexOf(bad[0])))
    }

    @Test
    fun `toggle and toggle all only affect selectable rows`() {
        val rows = BatchSelection.rowsFor(
            BatchLinks.parse("$mohenPaste\n\n今天天气真好\n\n$url2"),
        )
        assertEquals(3, rows.size)
        val oneOff = BatchSelection.toggle(rows, 0)
        assertFalse(oneOff[0].selected)
        assertTrue(oneOff[2].selected)
        assertEquals(1, BatchSelection.selectedSingleLinks(oneOff).size)
        val noneSelected = BatchSelection.toggleAll(rows, false)
        assertTrue(noneSelected.none { it.selected })
        assertEquals(0, BatchSelection.selectedSingleLinks(noneSelected).size)
        // The bad row stays unselected either way — toggleAll never checks it.
        val allSelected = BatchSelection.toggleAll(rows, true)
        assertTrue(allSelected[0].selected)
        assertTrue(allSelected[2].selected)
        assertFalse(allSelected[1].selected)
    }

    @Test
    fun `bare url row falls back to the link id as its title`() {
        val rows = BatchSelection.rowsFor(BatchLinks.parse(url2))
        assertEquals(1, rows.size)
        assertEquals("CONTENT-00190400-0000-4000-8000-000000000001", rows[0].displayName)
        assertEquals(url2, rows[0].detailLine)
    }

    @Test
    fun `empty input is an empty row list`() {
        assertTrue(BatchSelection.rowsFor(BatchLinks.parse("   \n ")).isEmpty())
        assertTrue(BatchSelection.selectedSingleLinks(emptyList()).isEmpty())
    }

    @Test
    fun `two urls on one line become two rows`() {
        val url1 =
            "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319"
        val rows = BatchSelection.rowsFor(BatchLinks.parse("$url1 $url2"))
        assertEquals(2, rows.size)
        assertEquals(2, BatchSelection.selectedSingleLinks(rows).size)
    }
}
