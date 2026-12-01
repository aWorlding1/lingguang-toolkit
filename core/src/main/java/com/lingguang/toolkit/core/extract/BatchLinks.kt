package com.lingguang.toolkit.core.extract

/**
 * Batch extraction input (v1.2.0): the user pastes several links at once —
 * one share link per line, or several whole share messages pasted back to
 * back. Each item is cleaned independently with [LinkCleaner]; items that
 * contain no link are reported as unparseable instead of failing the
 * whole batch, and duplicate links collapse to one item.
 *
 * Splitting rule: a pasted share message contains exactly one share URL
 * (or one CONTENT-/USER_PROFILE- token), so the input is split into
 * segments at blank lines first; a segment that still yields more than
 * one link (e.g. two bare URLs on one line) is split further per link
 * match. A line that is a bare URL/token on its own is its own item.
 */
object BatchLinks {

    data class Item(
        /** 0-based position in the batch, for per-item status display. */
        val index: Int,
        /** The raw pasted segment this item came from. */
        val raw: String,
        /** Cleaned link, or null when the segment holds no link. */
        val link: LinkCleaner.CleanLink?,
    ) {
        val ok: Boolean get() = link != null
    }

    data class Batch(val items: List<Item>) {
        val linkItems: List<Item> get() = items.filter { it.ok }
        val badItems: List<Item> get() = items.filter { !it.ok }
    }

    /** Split pasted text into items. Empty input yields an empty batch.
     * One blank-line-separated block = one paste (a share message spans
     * several lines); a block yields one item per link it contains, or a
     * single unparseable item when it holds no link at all. */
    fun parse(input: String): Batch {
        if (input.isBlank()) return Batch(emptyList())
        val items = ArrayList<Item>()
        val seen = HashSet<String>()
        for (block in input.split(Regex("\\n\\s*\\n"))) {
            val segment = block.trim()
            if (segment.isEmpty()) continue
            val links = findAllLinks(segment)
            if (links.isEmpty()) {
                items.add(Item(items.size, segment, null))
            } else {
                for (link in links) {
                    if (!seen.add(link.cleanUrl)) continue // dedupe
                    items.add(Item(items.size, segment, link))
                }
            }
        }
        // Re-index after dedupe.
        return Batch(items.mapIndexed { i, it -> it.copy(index = i) })
    }

    /**
     * All links inside one segment, in document order. A share message's
     * URL wins over a bare token in the same text (LinkCleaner already
     * prefers URLs); when a segment holds both a URL and a *different*
     * token (e.g. a message quoting a second link), both are returned.
     */
    fun findAllLinks(segment: String): List<LinkCleaner.CleanLink> {
        val found = ArrayList<Pair<Int, LinkCleaner.CleanLink>>()
        // First pass: URLs (LinkCleaner.detect on each URL match).
        val urlRe = Regex("""https?://[^\s"'<>　]+""")
        for (m in urlRe.findAll(segment)) {
            val link = LinkCleaner.detect(m.value) ?: continue
            found.add(m.range.first to link)
        }
        // Second pass: bare CONTENT-/USER_PROFILE- tokens not already
        // covered by a URL (a token inside a share URL is the same id).
        val tokenRe = Regex("""(?:CONTENT|USER_PROFILE)-[A-Za-z0-9\-_]{8,}""")
        for (m in tokenRe.findAll(segment)) {
            val link = LinkCleaner.detect(m.value) ?: continue
            found.add(m.range.first to link)
        }
        // Document order, deduped by clean URL.
        val seen = HashSet<String>()
        return found.sortedBy { it.first }
            .map { it.second }
            .filter { seen.add(it.cleanUrl) }
    }
}
