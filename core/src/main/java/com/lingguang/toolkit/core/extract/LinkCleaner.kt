package com.lingguang.toolkit.core.extract

/**
 * Paste auto-cleaning (v1.1.0 — the user's main complaint).
 *
 * Users copy the whole share message, e.g.:
 *   复制此口令打开灵光👉或直接点击查看我在灵光圈发现的宝藏："墨痕武道"
 *   https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319?sharemedium=others
 * and paste it into the app. v1.0.0 fed that raw text straight into the
 * HTTP Referer header, which OkHttp rejects
 * ("Unexpected char 0x590d at 0 in Referer value" — 0x590d is 复）.
 *
 * LinkCleaner takes arbitrary pasted text and returns the one clean thing
 * the app may use: { kind, id, cleanUrl }. The clean URL is always
 * exactly "https://www.lingguang.com/share/<id>" — no query string, no
 * fragment, no wrapper text. Nothing else from the paste survives.
 *
 * Handles:
 *  (a) the full share message above (Chinese wrapper text, emoji, quoted
 *      app name, URL with ?sharemedium=others or any other query/fragment)
 *  (b) a bare share URL (with or without query/fragment)
 *  (c) a bare CONTENT-... token
 *  (d) a bare USER_PROFILE-... token
 *  (e) a full profile homepage URL (…/share/USER_PROFILE-…, with query)
 *  (f) leading/trailing whitespace and newlines
 *
 * Validation: CONTENT- ids must be UUID-shaped (the real format); a
 * looser token shape is accepted as a fallback so an unusual-but-real id
 * is not dropped. When nothing link-like is found, clean() throws a
 * Chinese error; detect() returns null.
 */
object LinkCleaner {

    enum class Kind { SINGLE, PROFILE }

    data class CleanLink(val kind: Kind, val id: String, val cleanUrl: String) {
        val isProfile: Boolean get() = kind == Kind.PROFILE
    }

    class NoLinkException(message: String) : IllegalArgumentException(message)

    private const val SHARE_BASE = "https://www.lingguang.com/share/"

    /** A URL token: stops at whitespace, quotes, angle brackets, full-width space. */
    private val URL_RE = Regex("""https?://[^\s"'<>\u3000]+""")

    /**
     * CONTENT-<uuid-like>: the real id format — but NOT a strict UUID:
     * live ids are 8-4-4-4-14 (e.g. CONTENT-97c5042a-1009-43e9-9d08-
     * 7529447cf62319; the last group has 14 hex chars, not 12). A strict
     * {12} truncated the id — caught by the LinkCleanerTest spec case.
     */
    private val CONTENT_RE =
        Regex("""CONTENT-[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12,}""")

    /** Fallback for a non-UUID CONTENT- id (never drop a real id silently). */
    private val CONTENT_LOOSE_RE = Regex("""CONTENT-[A-Za-z0-9\-_]{8,}""")

    private val PROFILE_RE =
        Regex("""USER_PROFILE-[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12,}""")

    private val PROFILE_LOOSE_RE = Regex("""USER_PROFILE-[A-Za-z0-9\-_]{8,}""")

    /** Trailing punctuation that belongs to the surrounding sentence, not the URL. */
    private val TRAILING_PUNCT = charArrayOf(
        '.', '。', '，', ',', '、', '；', ';', '：', ':', '）', ')', '」', '』', '”', '"', '\'', '！', '!',
    )

    fun shareUrl(id: String): String = SHARE_BASE + id

    fun clean(input: String): CleanLink = detect(input)
        ?: throw NoLinkException("没有找到灵光分享链接，请粘贴包含 lingguang.com/share/… 或 CONTENT-… 的内容")

    fun detect(input: String?): CleanLink? {
        if (input.isNullOrBlank()) return null

        // 1. URLs first — the share message's URL is the authoritative id.
        for (m in URL_RE.findAll(input)) {
            val raw = m.value.trimEnd(*TRAILING_PUNCT)
            val noQuery = raw.substringBefore('#').substringBefore('?')
            val seg = noQuery.substringAfter("/share/", "")
            if (seg.isEmpty()) continue
            CONTENT_RE.find(seg)?.value?.let { return CleanLink(Kind.SINGLE, it, shareUrl(it)) }
            PROFILE_RE.find(seg)?.value?.let { return CleanLink(Kind.PROFILE, it, shareUrl(it)) }
            CONTENT_LOOSE_RE.find(seg)?.value?.let { return CleanLink(Kind.SINGLE, it, shareUrl(it)) }
            PROFILE_LOOSE_RE.find(seg)?.value?.let { return CleanLink(Kind.PROFILE, it, shareUrl(it)) }
        }

        // 2. Bare tokens (no URL at all in the paste).
        PROFILE_RE.find(input)?.value?.let { return CleanLink(Kind.PROFILE, it, shareUrl(it)) }
        CONTENT_RE.find(input)?.value?.let { return CleanLink(Kind.SINGLE, it, shareUrl(it)) }
        PROFILE_LOOSE_RE.find(input)?.value?.let { return CleanLink(Kind.PROFILE, it, shareUrl(it)) }
        CONTENT_LOOSE_RE.find(input)?.value?.let { return CleanLink(Kind.SINGLE, it, shareUrl(it)) }
        return null
    }
}
