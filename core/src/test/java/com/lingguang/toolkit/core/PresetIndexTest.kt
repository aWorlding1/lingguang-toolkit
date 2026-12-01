package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.PresetIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetIndexTest {

    @Test fun `valid index parses all entries`() {
        val text = """{"presets": [
            {"name": "极速+", "url": "https://example.com/fast.json"},
            {"name": "横屏", "url": "http://example.com/land.json"}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(2, r.valid.size)
        assertEquals("极速+", r.valid[0].name)
        assertEquals("https://example.com/fast.json", r.valid[0].url)
        assertTrue(r.invalid.isEmpty())
    }

    @Test fun `invalid entries are listed and skipped never silently dropped`() {
        val text = """{"presets": [
            {"name": "好的", "url": "https://example.com/ok.json"},
            {"name": "", "url": "https://example.com/noname.json"},
            {"name": "没链接"},
            {"name": "坏链接", "url": "ftp://example.com/x.json"},
            {"name": "空链接", "url": "https://"},
            "not-an-object"
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertEquals("好的", r.valid[0].name)
        assertEquals(5, r.invalid.size)
        assertTrue(r.invalid.any { it.reason.contains("缺少名称") })
        assertTrue(r.invalid.any { it.reason.contains("缺少链接") })
        assertTrue(r.invalid.any { it.reason.contains("不是 http(s)") })
        assertTrue(r.invalid.any { it.reason.contains("不是一个 JSON 对象") })
    }

    @Test fun `non-index JSON is a whole-index failure`() {
        assertNull(PresetIndex.parse("""{"nope": 1}"""))
        assertNull(PresetIndex.parse("not json"))
        assertNull(PresetIndex.parse("""{"presets": "nope"}"""))
    }

    @Test fun `empty presets array is valid and empty`() {
        val r = PresetIndex.parse("""{"presets": []}""")!!
        assertTrue(r.valid.isEmpty())
        assertTrue(r.invalid.isEmpty())
    }
}
