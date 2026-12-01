package com.lingguang.toolkit.core.library

/**
 * App-card templates (v1.5.0) — pure model, no Android APIs, so the
 * template inputs are unit-testable. The card itself is still composed
 * from a View in the app module (AppCard.buildCard); this object is
 * the single source of truth for WHAT the card shows and HOW each
 * style looks, so the app never hardcodes colours in two places.
 *
 * Every style shows the same composed view (cover + name + version +
 * size + package name) and differs only in its background/text
 * treatment:
 * - DARK （深色）: the v1.4.0 card — deep violet background, white
 *   text, gold "灵光打包" footer.
 * - LIGHT （浅色）: pale lavender background, dark violet text, same
 *   footer.
 * - MINIMAL （极简）: plain white background, near-black text, no
 *   footer line — just the app itself.
 *
 * The style choice is remembered (AppSettings) and picked in the
 * PreviewActivity share flow.
 */
object AppCardModel {

    enum class Style { DARK, LIGHT, MINIMAL }

    data class CardModel(
        val appName: String,
        val version: String,
        val sizeText: String,
        val packageName: String,
        val style: Style,
        /** Hex background colour, e.g. "#180446". */
        val backgroundColor: String,
        /** Hex colour of the app-name line. */
        val titleColor: String,
        /** Hex colour of the version/size line. */
        val subtitleColor: String,
        /** Hex colour of the package-name line. */
        val packageColor: String,
        /** Hex colour of the "灵光打包" footer line. */
        val accentColor: String,
        /** Whether the "灵光打包" footer line is shown. */
        val showFooter: Boolean,
        /** Whether a cover image was supplied. */
        val hasCover: Boolean,
    ) {
        /** The version/size line as shown on the card. */
        val versionLine: String get() = "版本 $version · $sizeText"
    }

    fun styleLabel(style: Style): String = when (style) {
        Style.DARK -> "深色"
        Style.LIGHT -> "浅色"
        Style.MINIMAL -> "极简"
    }

    fun styleFromName(name: String?): Style = runCatching {
        Style.valueOf(name ?: "")
    }.getOrDefault(Style.DARK)

    fun build(
        appName: String,
        version: String,
        sizeText: String,
        packageName: String,
        style: Style,
        hasCover: Boolean,
    ): CardModel {
        val (bg, title, subtitle, pkg, accent, footer) = when (style) {
            // DARK is the v1.4.0 card, unchanged.
            Style.DARK -> StyleColors("#180446", "#FFFFFF", "#E8DEF8", "#C9B8F0", "#FFD166", true)
            Style.LIGHT -> StyleColors("#F3EEFF", "#180446", "#4A3A6B", "#6B5A9E", "#8A6D00", true)
            Style.MINIMAL -> StyleColors("#FFFFFF", "#1A1A1A", "#555555", "#555555", "#1A1A1A", false)
        }
        return CardModel(
            appName = appName,
            version = version,
            sizeText = sizeText,
            packageName = packageName,
            style = style,
            backgroundColor = bg,
            titleColor = title,
            subtitleColor = subtitle,
            packageColor = pkg,
            accentColor = accent,
            showFooter = footer,
            hasCover = hasCover,
        )
    }

    private data class StyleColors(
        val background: String,
        val title: String,
        val subtitle: String,
        val packageColor: String,
        val accent: String,
        val footer: Boolean,
    )
}
