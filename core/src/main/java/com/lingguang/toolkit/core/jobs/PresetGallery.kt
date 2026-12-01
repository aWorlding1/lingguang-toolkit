package com.lingguang.toolkit.core.jobs

import com.lingguang.toolkit.core.apk.ApkPackager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Built-in preset gallery + preset-from-URL import (v1.4.0).
 *
 * The gallery is four named presets that ship with the app. They are
 * built-in: applying one never writes to the user's saved presets
 * (PresetStore) — the app only remembers the active preset's NAME,
 * and PresetStore.active() resolves a gallery name from here when no
 * user-saved preset has that name. A user preset with the same name
 * wins over the gallery entry (the user's own data is never shadowed
 * by a built-in).
 *
 * URL import fetches a preset JSON over HTTP and validates it with
 * the SAME codec as file import ([PackagingPreset.fromJson]) plus the
 * same bounds the app itself enforces: a non-blank name, a targetSdk
 * the packager actually ships a template for (28/34/35/36), a known
 * icon choice, and a package prefix that passes
 * [PackageNameValidator]. Anything else is rejected before it is
 * shown, let alone applied.
 */
object PresetGallery {

    data class GalleryPreset(
        val preset: PackagingPreset,
        /** Download concurrency this preset sets (null = leave as-is). */
        val concurrency: Int?,
        /** One line saying what the preset sets. */
        val description: String,
    )

    val GALLERY: List<GalleryPreset> = listOf(
        GalleryPreset(
            preset = PackagingPreset("极速", 28, ApkPackager.Orientation.PORTRAIT),
            concurrency = 16,
            description = "下载并发 16，targetSdk 28，竖屏——批量做应用时最快",
        ),
        GalleryPreset(
            preset = PackagingPreset("最兼容", 28, ApkPackager.Orientation.PORTRAIT),
            concurrency = null,
            description = "targetSdk 28，竖屏，封面图标——旧手机也能装",
        ),
        GalleryPreset(
            preset = PackagingPreset("横屏大屏", 34, ApkPackager.Orientation.LANDSCAPE),
            concurrency = null,
            description = "targetSdk 34，横屏——平板和大屏手机",
        ),
        GalleryPreset(
            preset = PackagingPreset("老年机", 28, ApkPackager.Orientation.PORTRAIT),
            concurrency = null,
            description = "targetSdk 28，竖屏，封面大图标——图标大、好认",
        ),
    )

    fun findByName(name: String): GalleryPreset? =
        GALLERY.firstOrNull { it.preset.name == name }

    /**
     * v1.5.0: the "发现预设" list ships with the four built-in
     * presets' own JSON export as its first entries — exported here
     * through the existing [PackagingPreset.toJson] codec (stored
     * locally as bundled JSON strings, no external dependency, no
     * invented URLs). Tapping one imports it with the same validator
     * as URL import ([parsePresetFromText]).
     */
    data class DiscoveryBundle(
        val name: String,
        val jsonText: String,
    )

    fun discoveryBundles(): List<DiscoveryBundle> =
        GALLERY.map { DiscoveryBundle(it.preset.name, it.preset.toJson().toString()) }

    /** One-line rendering of a preset's settings (shown before applying). */
    fun describe(preset: PackagingPreset): String =
        "版本 v${preset.version} · targetSdk ${preset.targetSdk} · " +
            "${if (preset.orientation == ApkPackager.Orientation.LANDSCAPE) "横屏" else "竖屏"} · " +
            "图标 ${preset.iconChoice} · 包前缀 ${preset.packagePrefix}"

    private val ALLOWED_TARGET_SDKS = setOf(28, 34, 35, 36)
    private val ALLOWED_ICON_CHOICES = setOf("COVER", "CUSTOM", "NONE")

    /**
     * v1.6.0: import decision for a preset whose name already exists.
     * A same-name preset with a HIGHER version must warn before being
     * overwritten ("已有更新的版本 vX，确定用 vY 覆盖吗？"); same-or-
     * newer incoming versions import without the warning. Null when
     * no same-name preset exists (plain import, no warning).
     */
    data class ImportDecision(
        /** Non-null when the UI must warn before overwriting. */
        val warning: String?,
    )

    fun importDecision(existing: PackagingPreset?, incoming: PackagingPreset): ImportDecision {
        if (existing == null) return ImportDecision(null)
        if (existing.version > incoming.version) {
            return ImportDecision(
                "已有更新的版本 v${existing.version}，确定用 v${incoming.version} 覆盖吗？",
            )
        }
        return ImportDecision(null)
    }

    /**
     * Parse + validate preset JSON text (from a URL, a file, or the
     * share sheet — all three go through this one function). Returns
     * null when the text is not a preset JSON object, or when any
     * field fails validation.
     */
    fun parsePresetFromText(text: String): PackagingPreset? {
        val obj = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(text) as? JsonObject
        }.getOrNull() ?: return null
        val preset = PackagingPreset.fromJson(obj) ?: return null
        if (preset.name.isBlank()) return null
        if (preset.targetSdk !in ALLOWED_TARGET_SDKS) return null
        if (preset.iconChoice !in ALLOWED_ICON_CHOICES) return null
        if (!PackageNameValidator.validate(preset.packagePrefix).ok) return null
        return preset
    }
}
