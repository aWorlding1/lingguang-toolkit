package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.jobs.PresetGallery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetGalleryTest {

    @Test fun `gallery has the four named presets with the specified settings`() {
        assertEquals(4, PresetGallery.GALLERY.size)
        val byName = PresetGallery.GALLERY.associateBy { it.preset.name }
        val fast = byName["极速"]!!
        assertEquals(16, fast.concurrency)
        assertEquals(28, fast.preset.targetSdk)
        assertEquals(ApkPackager.Orientation.PORTRAIT, fast.preset.orientation)
        assertTrue(fast.description.isNotBlank())

        val compat = byName["最兼容"]!!
        assertEquals(28, compat.preset.targetSdk)
        assertEquals(ApkPackager.Orientation.PORTRAIT, compat.preset.orientation)
        assertEquals("COVER", compat.preset.iconChoice)
        assertNull(compat.concurrency)

        val landscape = byName["横屏大屏"]!!
        assertEquals(34, landscape.preset.targetSdk)
        assertEquals(ApkPackager.Orientation.LANDSCAPE, landscape.preset.orientation)

        val senior = byName["老年机"]!!
        assertEquals(28, senior.preset.targetSdk)
        assertEquals(ApkPackager.Orientation.PORTRAIT, senior.preset.orientation)
        assertTrue(senior.description.isNotBlank())
    }

    @Test fun `gallery lookup by name`() {
        assertNotNull(PresetGallery.findByName("极速"))
        assertNull(PresetGallery.findByName("不存在"))
    }

    @Test fun `valid preset JSON from a URL parses`() {
        val preset = PresetGallery.parsePresetFromText(
            """{"name":"我的横屏","targetSdk":35,"orientation":"LANDSCAPE","iconChoice":"COVER","packagePrefix":"com.flashapp"}""",
        )!!
        assertEquals("我的横屏", preset.name)
        assertEquals(35, preset.targetSdk)
        assertEquals(ApkPackager.Orientation.LANDSCAPE, preset.orientation)
    }

    @Test fun `missing optional fields fall back to defaults like file import`() {
        val preset = PresetGallery.parsePresetFromText("""{"name":"精简","targetSdk":34}""")!!
        assertEquals(ApkPackager.Orientation.PORTRAIT, preset.orientation)
        assertEquals("COVER", preset.iconChoice)
        assertEquals("com.flashapp", preset.packagePrefix)
    }

    @Test fun `invalid preset JSON from a URL is rejected`() {
        assertNull(PresetGallery.parsePresetFromText("not json"))
        assertNull(PresetGallery.parsePresetFromText("""{"nope":1}"""))
        assertNull(PresetGallery.parsePresetFromText("""{"name":"","targetSdk":28}"""))
        assertNull(PresetGallery.parsePresetFromText("""[1,2,3]"""))
    }

    @Test fun `unsupported targetSdk is rejected`() {
        assertNull(PresetGallery.parsePresetFromText("""{"name":"坏","targetSdk":29}"""))
        assertNull(PresetGallery.parsePresetFromText("""{"name":"坏","targetSdk":21}"""))
    }

    @Test fun `bad icon choice and bad package prefix are rejected`() {
        assertNull(PresetGallery.parsePresetFromText(
            """{"name":"坏","targetSdk":28,"iconChoice":"HUGE"}""",
        ))
        assertNull(PresetGallery.parsePresetFromText(
            """{"name":"坏","targetSdk":28,"packagePrefix":"com.lingguang.toolkit"}""",
        ))
        assertNull(PresetGallery.parsePresetFromText(
            """{"name":"坏","targetSdk":28,"packagePrefix":"Bad Prefix"}""",
        ))
    }

    @Test fun `describe renders the settings on one line`() {
        val line = PresetGallery.describe(PresetGallery.GALLERY[2].preset)
        assertTrue(line.contains("targetSdk 34"))
        assertTrue(line.contains("横屏"))
    }
}
