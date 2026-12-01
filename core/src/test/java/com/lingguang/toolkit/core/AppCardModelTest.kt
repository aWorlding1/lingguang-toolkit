package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.PresetGallery
import com.lingguang.toolkit.core.library.AppCardModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCardModelTest {

    @Test fun `every style carries all card fields`() {
        for (style in AppCardModel.Style.values()) {
            val model = AppCardModel.build(
                appName = "美妆店模拟器",
                version = "1.0.33",
                sizeText = "7.1 MB",
                packageName = "com.flashapp.meizhuangdian",
                style = style,
                hasCover = true,
            )
            assertEquals("美妆店模拟器", model.appName)
            assertEquals("1.0.33", model.version)
            assertEquals("7.1 MB", model.sizeText)
            assertEquals("com.flashapp.meizhuangdian", model.packageName)
            assertEquals(style, model.style)
            assertTrue(model.hasCover)
            assertEquals("版本 1.0.33 · 7.1 MB", model.versionLine)
            assertTrue(model.backgroundColor.startsWith("#"))
            assertTrue(model.titleColor.startsWith("#"))
            assertTrue(model.subtitleColor.startsWith("#"))
            assertTrue(model.packageColor.startsWith("#"))
            assertTrue(model.accentColor.startsWith("#"))
        }
    }

    @Test fun `styles are visibly distinct treatments of the same card`() {
        val dark = AppCardModel.build("A", "1", "1 MB", "com.flashapp.a", AppCardModel.Style.DARK, true)
        val light = AppCardModel.build("A", "1", "1 MB", "com.flashapp.a", AppCardModel.Style.LIGHT, true)
        val minimal = AppCardModel.build("A", "1", "1 MB", "com.flashapp.a", AppCardModel.Style.MINIMAL, true)
        assertNotEquals(dark.backgroundColor, light.backgroundColor)
        assertNotEquals(dark.backgroundColor, minimal.backgroundColor)
        assertNotEquals(dark.titleColor, light.titleColor)
        assertTrue(dark.showFooter)
        assertTrue(light.showFooter)
        assertFalse(minimal.showFooter)
        // The dark style is the v1.4.0 card, unchanged.
        assertEquals("#180446", dark.backgroundColor)
        assertEquals("#FFFFFF", dark.titleColor)
        assertEquals("#C9B8F0", dark.packageColor)
        assertEquals("#FFD166", dark.accentColor)
    }

    @Test fun `style names round-trip and unknown names fall back to dark`() {
        assertEquals(AppCardModel.Style.LIGHT, AppCardModel.styleFromName("LIGHT"))
        assertEquals(AppCardModel.Style.MINIMAL, AppCardModel.styleFromName("MINIMAL"))
        assertEquals(AppCardModel.Style.DARK, AppCardModel.styleFromName(null))
        assertEquals(AppCardModel.Style.DARK, AppCardModel.styleFromName("BOGUS"))
        assertEquals("深色", AppCardModel.styleLabel(AppCardModel.Style.DARK))
        assertEquals("浅色", AppCardModel.styleLabel(AppCardModel.Style.LIGHT))
        assertEquals("极简", AppCardModel.styleLabel(AppCardModel.Style.MINIMAL))
    }

    @Test fun `a card without a cover still builds`() {
        val model = AppCardModel.build("A", "1", "1 MB", "com.flashapp.a", AppCardModel.Style.DARK, false)
        assertFalse(model.hasCover)
        assertEquals("A", model.appName)
    }

    @Test fun `discovery bundles export the built-ins through the preset codec`() {
        val bundles = PresetGallery.discoveryBundles()
        assertEquals(PresetGallery.GALLERY.size, bundles.size)
        for ((i, bundle) in bundles.withIndex()) {
            assertEquals(PresetGallery.GALLERY[i].preset.name, bundle.name)
            // The bundled JSON parses back to the same preset through
            // the same validator URL import uses.
            val parsed = PresetGallery.parsePresetFromText(bundle.jsonText)
            assertEquals(PresetGallery.GALLERY[i].preset, parsed)
        }
    }
}
