package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.PresetIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetIndexV2Test {

    @Test fun `v2 entries parse description and minVersion`() {
        val text = """{"presets": [
            {"name": "极速+", "url": "https://example.com/fast.json", "description": "更快更稳", "minVersion": 3}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertEquals("极速+", r.valid[0].name)
        assertEquals("更快更稳", r.valid[0].description)
        assertEquals(3, r.valid[0].minVersion)
        assertTrue(r.invalid.isEmpty())
    }

    @Test fun `v1 entries without the new fields still parse with defaults`() {
        val text = """{"presets": [
            {"name": "老索引", "url": "https://example.com/old.json"}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertNull(r.valid[0].description)
        assertEquals(1, r.valid[0].minVersion)
    }

    @Test fun `bad v2 fields are listed and skipped never silently dropped`() {
        val text = """{"presets": [
            {"name": "好的", "url": "https://example.com/ok.json"},
            {"name": "坏描述", "url": "https://example.com/a.json", "description": 42},
            {"name": "负版本", "url": "https://example.com/b.json", "minVersion": -1},
            {"name": "版本不是数", "url": "https://example.com/c.json", "minVersion": "高"},
            {"name": "小数版本", "url": "https://example.com/d.json", "minVersion": 1.5}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertEquals("好的", r.valid[0].name)
        assertEquals(4, r.invalid.size)
        assertTrue(r.invalid.any { it.label == "坏描述" && it.reason.contains("描述不是字符串") })
        assertTrue(r.invalid.any { it.label == "负版本" && it.reason.contains("最低版本不是非负整数") })
        assertTrue(r.invalid.any { it.label == "版本不是数" && it.reason.contains("最低版本不是非负整数") })
        assertTrue(r.invalid.any { it.label == "小数版本" && it.reason.contains("最低版本不是非负整数") })
    }

    @Test fun `minVersion zero is allowed`() {
        val text = """{"presets": [
            {"name": "零", "url": "https://example.com/z.json", "minVersion": 0}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertEquals(0, r.valid[0].minVersion)
    }

    @Test fun `null v2 fields count as absent`() {
        val text = """{"presets": [
            {"name": "空", "url": "https://example.com/n.json", "description": null, "minVersion": null}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertNull(r.valid[0].description)
        assertEquals(1, r.valid[0].minVersion)
    }

    // --- v1.8.0: author / updated fields + minVersionCheck ---

    @Test fun `author and updated parse when present`() {
        val text = """{"presets": [
            {"name": "带作者", "url": "https://example.com/a.json", "author": "陈丹丹", "updated": "2026-11-29"}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertEquals("陈丹丹", r.valid[0].author)
        assertEquals("2026-11-29", r.valid[0].updated)
        assertTrue(r.invalid.isEmpty())
    }

    @Test fun `author and updated absent means null`() {
        val text = """{"presets": [
            {"name": "无作者", "url": "https://example.com/a.json"}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertNull(r.valid[0].author)
        assertNull(r.valid[0].updated)
    }

    @Test fun `author and updated null counts as absent`() {
        val text = """{"presets": [
            {"name": "空作者", "url": "https://example.com/a.json", "author": null, "updated": null}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertNull(r.valid[0].author)
        assertNull(r.valid[0].updated)
    }

    @Test fun `author and updated wrong type are listed as invalid`() {
        val text = """{"presets": [
            {"name": "好的", "url": "https://example.com/ok.json"},
            {"name": "作者不是串", "url": "https://example.com/a.json", "author": 42},
            {"name": "更新不是串", "url": "https://example.com/b.json", "updated": true}
        ]}"""
        val r = PresetIndex.parse(text)!!
        assertEquals(1, r.valid.size)
        assertEquals("好的", r.valid[0].name)
        assertEquals(2, r.invalid.size)
        assertTrue(r.invalid.any { it.label == "作者不是串" && it.reason.contains("作者不是字符串") })
        assertTrue(r.invalid.any { it.label == "更新不是串" && it.reason.contains("更新时间不是字符串") })
    }

    @Test fun `minVersionCheck no warn when app is new enough`() {
        val entry = PresetIndex.IndexEntry("快", "https://example.com/f.json", minVersion = 1)
        val check = PresetIndex.minVersionCheck(entry, 9)
        assertTrue(!check.warn)
        assertNull(check.message)
    }

    @Test fun `minVersionCheck warns when app is too old`() {
        val entry = PresetIndex.IndexEntry("新", "https://example.com/n.json", minVersion = 10)
        val check = PresetIndex.minVersionCheck(entry, 9)
        assertTrue(check.warn)
        assertTrue(check.message!!.contains("v10"))
        assertTrue(check.message!!.contains("v9"))
    }

    @Test fun `minVersionCheck minVersion zero never warns`() {
        val entry = PresetIndex.IndexEntry("零", "https://example.com/z.json", minVersion = 0)
        assertTrue(!PresetIndex.minVersionCheck(entry, 9).warn)
    }
}
