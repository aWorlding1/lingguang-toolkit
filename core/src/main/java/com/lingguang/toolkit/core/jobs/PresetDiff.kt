package com.lingguang.toolkit.core.jobs

import com.lingguang.toolkit.core.apk.ApkPackager

/**
 * Preset diff view (v1.7.0) — pure comparison, no Android APIs, so
 * the rule is unit-testable. Before an imported preset is applied,
 * the screen shows WHAT CHANGES vs the active preset, field by
 * field — targetSdk, orientation, concurrency, icon choice, package
 * prefix — each marked 相同 (unchanged) or "旧值 → 新值". The preset
 * is only applied when the user confirms the dialog.
 *
 * An imported preset carries no concurrency of its own (concurrency
 * lives in AppSettings, not in the preset JSON — only the built-in
 * gallery presets set one), so [incomingConcurrency] is null for a
 * plain import and the row reads "保持当前（N）" instead of a change.
 */
object PresetDiff {

    data class FieldDiff(
        /** e.g. "targetSdk", "方向", "下载并发", "图标", "包名前缀". */
        val field: String,
        val oldText: String,
        val newText: String,
        val changed: Boolean,
    ) {
        /** "targetSdk：28 → 34" or "targetSdk：28（相同）". */
        fun line(): String =
            if (changed) "$field：$oldText → $newText" else "$field：$oldText（相同）"
    }

    data class Diff(
        val fields: List<FieldDiff>,
    ) {
        val hasChanges: Boolean get() = fields.any { it.changed }
        val changedCount: Int get() = fields.count { it.changed }
    }

    fun diff(
        active: PackagingPreset,
        incoming: PackagingPreset,
        activeConcurrency: Int,
        incomingConcurrency: Int? = null,
    ): Diff {
        val fields = ArrayList<FieldDiff>()
        fields.add(
            FieldDiff(
                field = "targetSdk",
                oldText = active.targetSdk.toString(),
                newText = incoming.targetSdk.toString(),
                changed = active.targetSdk != incoming.targetSdk,
            ),
        )
        fun orientationText(o: ApkPackager.Orientation): String =
            if (o == ApkPackager.Orientation.LANDSCAPE) "横屏" else "竖屏"
        fields.add(
            FieldDiff(
                field = "方向",
                oldText = orientationText(active.orientation),
                newText = orientationText(incoming.orientation),
                changed = active.orientation != incoming.orientation,
            ),
        )
        fields.add(
            FieldDiff(
                field = "下载并发",
                oldText = activeConcurrency.toString(),
                newText = incomingConcurrency?.toString() ?: "保持当前（$activeConcurrency）",
                changed = incomingConcurrency != null && incomingConcurrency != activeConcurrency,
            ),
        )
        fields.add(
            FieldDiff(
                field = "图标",
                oldText = active.iconChoice,
                newText = incoming.iconChoice,
                changed = active.iconChoice != incoming.iconChoice,
            ),
        )
        fields.add(
            FieldDiff(
                field = "包名前缀",
                oldText = active.packagePrefix,
                newText = incoming.packagePrefix,
                changed = active.packagePrefix != incoming.packagePrefix,
            ),
        )
        return Diff(fields)
    }

    /**
     * The diff as the confirm dialog's body (header + one line per
     * field). v1.9.0: when the imported preset came from an index
     * entry, its author + updated lines go at the TOP (when
     * present) — the user sees who made the preset and when it was
     * last updated before the field-by-field diff.
     */
    fun formatText(
        activeName: String,
        incoming: PackagingPreset,
        diff: Diff,
        incomingAuthor: String? = null,
        incomingUpdated: String? = null,
    ): String = buildString {
        appendLine("导入预设「${incoming.name}」与当前预设「$activeName」的差别：")
        if (!incomingAuthor.isNullOrBlank()) appendLine("作者：$incomingAuthor")
        if (!incomingUpdated.isNullOrBlank()) appendLine("更新：$incomingUpdated")
        appendLine()
        for (f in diff.fields) appendLine(f.line())
        if (!diff.hasChanges) appendLine("\n与当前预设完全相同，应用后没有任何变化。")
    }
}
