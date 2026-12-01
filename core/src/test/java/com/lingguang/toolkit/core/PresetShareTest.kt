package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.jobs.PackagingPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PresetShareTest {

    @Test fun `one preset round-trips through its share JSON`() {
        val preset = PackagingPreset(
            name = "我的横屏",
            targetSdk = 35,
            orientation = ApkPackager.Orientation.LANDSCAPE,
            iconChoice = "CUSTOM",
            packagePrefix = "com.example",
        )
        val json = preset.toJson()
        val back = PackagingPreset.fromJson(json)!!
        assertEquals(preset, back)
    }

    @Test fun `invalid share JSON is rejected`() {
        assertNull(PackagingPreset.fromJson(
            kotlinx.serialization.json.Json.parseToJsonElement("""{"nope":1}""")
                as kotlinx.serialization.json.JsonObject,
        ))
    }

    @Test fun `missing optional fields fall back to defaults`() {
        val back = PackagingPreset.fromJson(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"name":"精简","targetSdk":34}""",
            ) as kotlinx.serialization.json.JsonObject,
        )!!
        assertEquals("精简", back.name)
        assertEquals(34, back.targetSdk)
        assertEquals(ApkPackager.Orientation.PORTRAIT, back.orientation)
        assertEquals("COVER", back.iconChoice)
        assertEquals("com.flashapp", back.packagePrefix)
    }
}
