package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.jobs.PackagingPreset
import com.lingguang.toolkit.core.jobs.PresetGallery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetVersionTest {

    @Test fun `preset without version decodes as v1`() {
        val text = """{"name":"旧预设","targetSdk":28,"orientation":"PORTRAIT","iconChoice":"COVER","packagePrefix":"com.flashapp"}"""
        val preset = PresetGallery.parsePresetFromText(text)!!
        assertEquals(1, preset.version)
    }

    @Test fun `preset with version round-trips through the codec`() {
        val preset = PackagingPreset("新预设", 34, ApkPackager.Orientation.LANDSCAPE, version = 3)
        val back = PresetGallery.parsePresetFromText(preset.toJson().toString())!!
        assertEquals(3, back.version)
        assertEquals("新预设", back.name)
        assertEquals(34, back.targetSdk)
    }

    @Test fun `downgrade import warns before overwriting`() {
        val existing = PackagingPreset("我的预设", 28, ApkPackager.Orientation.PORTRAIT, version = 5)
        val incoming = PackagingPreset("我的预设", 28, ApkPackager.Orientation.PORTRAIT, version = 2)
        val decision = PresetGallery.importDecision(existing, incoming)
        assertTrue(decision.warning!!.contains("已有更新的版本 v5"))
        assertTrue(decision.warning.contains("用 v2 覆盖"))
    }

    @Test fun `same or newer version imports without warning`() {
        val existing = PackagingPreset("我的预设", 28, ApkPackager.Orientation.PORTRAIT, version = 2)
        assertNull(PresetGallery.importDecision(existing, existing.copy(version = 2)).warning)
        assertNull(PresetGallery.importDecision(existing, existing.copy(version = 3)).warning)
        assertNull(PresetGallery.importDecision(null, existing).warning)
    }
}
