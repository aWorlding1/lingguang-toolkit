package com.lingguang.toolkit.core.jobs

import com.lingguang.toolkit.core.apk.ApkPackager
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Named packaging presets (v1.2.0, Pro mode): one tap applies a saved
 * combination of targetSdk + orientation + icon choice + package prefix.
 * Stored as JSON in the app's SharedPreferences (PresetStore); this
 * object is the pure encode/decode + the built-in defaults.
 */
data class PackagingPreset(
    val name: String,
    val targetSdk: Int,
    val orientation: ApkPackager.Orientation,
    /** COVER = bundle cover (default), CUSTOM = user-picked image, NONE = template icon. */
    val iconChoice: String = "COVER",
    /** Package prefix; the segment is appended (default "com.flashapp"). */
    val packagePrefix: String = "com.flashapp",
    /**
     * v1.6.0: preset version (integer, default 1). Backward
     * compatible — presets without the field decode as version 1.
     * On import, a same-name preset with a HIGHER version warns
     * before overwriting (see PresetGallery.importDecision).
     */
    val version: Int = 1,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("name", name)
        put("targetSdk", targetSdk)
        put("orientation", orientation.name)
        put("iconChoice", iconChoice)
        put("packagePrefix", packagePrefix)
        put("version", version)
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        val DEFAULTS = listOf(
            PackagingPreset("默认", 28, ApkPackager.Orientation.PORTRAIT),
            PackagingPreset("高兼容", 28, ApkPackager.Orientation.PORTRAIT),
            PackagingPreset("最新 Target", 36, ApkPackager.Orientation.PORTRAIT),
            PackagingPreset("横屏", 28, ApkPackager.Orientation.LANDSCAPE),
        )

        fun fromJson(obj: JsonObject): PackagingPreset? = runCatching {
            val orientation = runCatching {
                ApkPackager.Orientation.valueOf(
                    obj["orientation"]?.jsonPrimitive?.contentOrNull ?: "PORTRAIT",
                )
            }.getOrDefault(ApkPackager.Orientation.PORTRAIT)
            PackagingPreset(
                name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return null,
                targetSdk = obj["targetSdk"]?.jsonPrimitive?.intOrNull ?: 28,
                orientation = orientation,
                iconChoice = obj["iconChoice"]?.jsonPrimitive?.contentOrNull ?: "COVER",
                packagePrefix = obj["packagePrefix"]?.jsonPrimitive?.contentOrNull
                    ?: "com.flashapp",
                // v1.6.0: presets without a version field decode as v1.
                version = obj["version"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(1) ?: 1,
            )
        }.getOrNull()

        fun encodeList(presets: List<PackagingPreset>): String {
            val arr = kotlinx.serialization.json.JsonArray(presets.map { it.toJson() })
            return json.encodeToString(
                kotlinx.serialization.json.JsonArray.serializer(), arr,
            )
        }

        fun decodeList(raw: String): List<PackagingPreset> {
            if (raw.isBlank()) return DEFAULTS
            return runCatching {
                json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonArray
            }.getOrNull()?.mapNotNull { (it as? JsonObject)?.let { o -> fromJson(o) } }
                ?.takeIf { it.isNotEmpty() } ?: DEFAULTS
        }
    }
}
