package com.lingguang.toolkit.core.extract

/**
 * Multi-link selection list (v1.12.0) — the UI half of [BatchLinks].
 *
 * The user pastes a block of text with several links; [BatchLinks.parse]
 * turns it into items, and this object turns items into selectable rows
 * for the batch screen:
 *  - a share-link row is selected by default and enqueues an
 *    EXTRACT_AND_PACKAGE job;
 *  - a profile-homepage row is selected by default but is NOT enqueued
 *    — tapping it opens ProfileActivity's per-app selection instead;
 *  - an unparseable row is shown BY NAME (its raw text) and is NOT
 *    selectable — garbage lines are reported, never silently dropped;
 *  - duplicate links already collapsed to one item by [BatchLinks.parse],
 *    so they can never produce two rows.
 *
 * Pure JVM logic, no Android APIs.
 */
object BatchSelection {

    data class Row(val item: BatchLinks.Item, val selected: Boolean) {
        val link: LinkCleaner.CleanLink? get() = item.link
        val isBad: Boolean get() = link == null
        val isProfile: Boolean get() = link?.isProfile == true
        /** Only real links can be checked; bad rows are display-only. */
        val selectable: Boolean get() = link != null
        val kindLabel: String
            get() = when {
                isBad -> "无法识别"
                isProfile -> "作者主页"
                else -> "分享链接"
            }
        /** App name from the quoted share text, else the link id, else the raw line. */
        val displayName: String get() = displayName(item.raw, link)
        /** Second line of the row: the clean URL, or the raw text for bad rows. */
        val detailLine: String get() = link?.cleanUrl ?: item.raw
    }

    /** Rows for a parsed batch: every link row checked, every bad row unchecked. */
    fun rowsFor(batch: BatchLinks.Batch): List<Row> =
        batch.items.map { Row(it, selected = it.ok) }

    /** Toggle one row (a no-op for unselectable bad rows). */
    fun toggle(rows: List<Row>, index: Int): List<Row> {
        if (index !in rows.indices) return rows
        val row = rows[index]
        if (!row.selectable) return rows
        return rows.mapIndexed { i, r -> if (i == index) r.copy(selected = !r.selected) else r }
    }

    /** Check/uncheck every selectable row at once. */
    fun toggleAll(rows: List<Row>, select: Boolean): List<Row> =
        rows.map { if (it.selectable) it.copy(selected = select) else it }

    /** Selected SINGLE links — the ones 批量提取 enqueues. */
    fun selectedSingleLinks(rows: List<Row>): List<LinkCleaner.CleanLink> =
        rows.filter { it.selected && it.link != null && !it.isProfile }.map { it.link!! }

    /** Selected PROFILE links — opened in ProfileActivity, never enqueued. */
    fun selectedProfileLinks(rows: List<Row>): List<LinkCleaner.CleanLink> =
        rows.filter { it.selected && it.isProfile }.map { it.link!! }

    /**
     * Row title: the app name quoted in the share message
     * ("墨痕武道" in 复制此口令…："墨痕武道" https://…), else the link
     * id for a bare URL/token, else the first non-blank raw line
     * (truncated) for an unparseable row.
     */
    fun displayName(raw: String, link: LinkCleaner.CleanLink?): String {
        val quoted = Regex("""[“"「]([^”"」]{1,40})[”"」]""")
            .find(raw)?.groupValues?.get(1)?.trim()
        if (!quoted.isNullOrBlank()) return quoted
        if (link != null) return link.id
        return raw.lineSequence().firstOrNull { it.isNotBlank() }
            ?.trim()?.take(48) ?: "无法识别的内容"
    }
}
