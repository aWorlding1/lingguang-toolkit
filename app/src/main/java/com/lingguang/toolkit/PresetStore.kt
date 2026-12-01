package com.lingguang.toolkit

import android.content.Context
import com.lingguang.toolkit.core.jobs.PackagingPreset

/** Packaging presets persisted in SharedPreferences (v1.2.0, Pro mode). */
object PresetStore {
    private const val PREFS = "lingguang_presets"
    private const val KEY = "presets"

    fun load(context: Context): List<PackagingPreset> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "") ?: ""
        return PackagingPreset.decodeList(raw)
    }

    /** Raw store string, for the full-set backup (v1.3.0). */
    fun raw(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    fun restoreRaw(context: Context, raw: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, raw).apply()
    }

    fun save(context: Context, presets: List<PackagingPreset>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, PackagingPreset.encodeList(presets))
            .apply()
    }

    fun active(context: Context): PackagingPreset {
        val name = AppSettings.getPresetName(context)
        val presets = load(context)
        // User-saved presets first; a gallery name resolves from the
        // built-in gallery (v1.4.0) when no user preset has that name.
        return presets.firstOrNull { it.name == name }
            ?: name?.let { com.lingguang.toolkit.core.jobs.PresetGallery.findByName(it)?.preset }
            // Empty store (e.g. a saved name with no presets at all):
            // presets.first() throws NoSuchElementException — fall back
            // to the built-in default instead of crashing on launch.
            ?: presets.firstOrNull()
            ?: PackagingPreset.DEFAULTS.first()
    }

    fun addOrReplace(context: Context, preset: PackagingPreset) {
        val presets = load(context).filter { it.name != preset.name } + preset
        save(context, presets)
    }

    fun remove(context: Context, name: String) {
        save(context, load(context).filter { it.name != name })
        if (AppSettings.getPresetName(context) == name) {
            AppSettings.setPresetName(context, null)
        }
    }
}
