package com.lingguang.toolkit.core.jobs

/**
 * Per-app package-name override validation (v1.3.0, Pro mode) — pure
 * logic, shared by the MainActivity package field and the BatchService
 * (which re-validates any override a job carries).
 *
 * Rules (Android package-name conventions, matching the regex the
 * MainActivity field enforced since v1.1.0):
 *   - at least two dot-separated segments, each matching
 *     [a-z][a-z0-9_]* (lowercase start, letters/digits/underscore);
 *   - total length ≤ 255;
 *   - must not be the service app's own package (installing a second
 *     copy of the toolkit under its own id is never what the user
 *     wants, and the installer would reject it as a downgrade);
 *   - must not start with "com.template" (the template's package —
 *     a packaged APK must never keep the template id, or two packaged
 *     apps would collide with each other).
 */
object PackageNameValidator {

    const val SERVICE_PACKAGE = "com.lingguang.toolkit"
    const val TEMPLATE_PREFIX = "com.template"

    data class Result(val ok: Boolean, val error: String? = null)

    private val SEGMENT = Regex("[a-z][a-z0-9_]*")

    fun validate(pkg: String?): Result {
        if (pkg.isNullOrBlank()) return Result(false, "包名不能为空")
        val p = pkg.trim()
        if (p.length > 255) return Result(false, "包名太长（超过 255 字符）")
        if (p == SERVICE_PACKAGE) return Result(false, "不能用灵光打包自己的包名")
        if (p == TEMPLATE_PREFIX || p.startsWith("$TEMPLATE_PREFIX.")) {
            return Result(false, "不能用模板的包名（com.template…）")
        }
        val segments = p.split(".")
        if (segments.size < 2) return Result(false, "包名至少要有两段，例如 com.flashapp.meizhuangdian")
        for (seg in segments) {
            if (seg.isEmpty()) return Result(false, "包名里有空段（连续的点）")
            if (!SEGMENT.matches(seg)) {
                return Result(false, "包名每段必须以小写字母开头，只能含小写字母、数字、下划线：$seg")
            }
        }
        return Result(true)
    }
}
