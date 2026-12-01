package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.BatchLinks
import com.lingguang.toolkit.core.extract.LinkCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchLinksTest {

    private val url1 = "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319"
    private val url2 = "https://www.lingguang.com/share/CONTENT-00190400-0000-4000-8000-000000000001"
    private val url3 = "https://www.lingguang.com/share/CONTENT-00190400-0000-4000-8000-000000000002"

    @Test
    fun `three bare urls one per line become three items`() {
        val batch = BatchLinks.parse("$url1\n$url2\n$url3")
        assertEquals(3, batch.items.size)
        assertEquals(3, batch.linkItems.size)
        assertTrue(batch.badItems.isEmpty())
        assertEquals(url1, batch.items[0].link!!.cleanUrl)
    }

    @Test
    fun `two whole share messages separated by a blank line become two items`() {
        val msg1 = "复制此口令打开灵光👉\"墨痕武道\"\n$url1?sharemedium=others"
        val msg2 = "我在灵光圈发现的宝藏：\"网恋模拟器\"\n$url2"
        val batch = BatchLinks.parse("$msg1\n\n$msg2")
        assertEquals(2, batch.linkItems.size)
        assertEquals("CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319", batch.items[0].link!!.id)
        assertEquals("CONTENT-00190400-0000-4000-8000-000000000001", batch.items[1].link!!.id)
    }

    @Test
    fun `duplicate links collapse to one item`() {
        val batch = BatchLinks.parse("$url1\n$url1\n$url1")
        assertEquals(1, batch.linkItems.size)
    }

    @Test
    fun `a block with no link becomes a bad item, not a batch failure`() {
        val batch = BatchLinks.parse("$url1\n\n今天天气真好\n\n$url2")
        assertEquals(3, batch.items.size)
        assertEquals(2, batch.linkItems.size)
        assertEquals(1, batch.badItems.size)
        assertEquals("今天天气真好", batch.badItems[0].raw)
    }

    @Test
    fun `profile token and single link mix keeps kinds`() {
        val profile = "USER_PROFILE-b483d1e2-0000-4000-8000-000000000001"
        val batch = BatchLinks.parse("$profile\n$url1")
        assertEquals(2, batch.linkItems.size)
        assertTrue(batch.items[0].link!!.isProfile)
        assertEquals(LinkCleaner.Kind.SINGLE, batch.items[1].link!!.kind)
    }

    @Test
    fun `empty input is an empty batch`() {
        assertTrue(BatchLinks.parse("   \n ").items.isEmpty())
    }

    @Test
    fun `two urls on one line both found`() {
        val batch = BatchLinks.parse("$url1 $url2")
        assertEquals(2, batch.linkItems.size)
    }
}
