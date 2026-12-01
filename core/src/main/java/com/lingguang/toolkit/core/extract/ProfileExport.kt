package com.lingguang.toolkit.core.extract

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Full profile-homepage export (v1.2.0) — parity with the Doubao skill
 * scripts/profile_extract.py, which the user sent on 2026-11-28.
 * Same outputs, same shapes, same file names:
 *
 *   apps.json                    — always written, rawCard kept per app
 *   灵光闪应用链接清单.md           — header + link table + plain list + per-item detail
 *   apps.csv                     — same CSV_FIELDS order as the skill
 *   index.html                   — static card grid (local covers when present)
 *   covers/                      — 01-<artifactId|contentId>.<ext> per app
 *
 * Pure functions over [ProfileData] (plus a fetch callback for covers),
 * so the whole export is unit-testable without network.
 */
object ProfileExport {

    val CSV_FIELDS = listOf(
        "index", "contentType", "contentId", "appName", "title",
        "artifactId", "instanceId", "version", "status", "packageUrl",
        "coverImage", "coverLocal", "createTimeText", "praiseCount",
        "replyCount", "favoriteCount", "remixCount", "summary",
    )

    private val prettyJson = Json { prettyPrint = true }

    /** apps.json content: the skill's parse_profile() dict, verbatim field set. */
    fun appsJson(profile: ProfileData): String {
        val obj = buildJsonObject {
            put("nickName", profile.nickName)
            put("userId", profile.userId)
            profile.fansCount?.let { put("fansCount", it) }
            profile.followCount?.let { put("followCount", it) }
            put("avatar", profile.avatar)
            put("appCount", profile.apps.size)
            put("apps", JsonArray(profile.apps.map { appJson(it) }))
        }
        return prettyJson.encodeToString(JsonObject.serializer(), obj)
    }

    /** One app entry of apps.json (parse_card() field set, same order). */
    fun appJson(app: ProfileApp): JsonObject = buildJsonObject {
        put("index", app.index)
        put("contentId", app.contentId)
        put("contentType", app.contentType)
        put("relatedBizId", app.relatedBizId)
        put("appName", app.appName)
        put("title", app.title)
        put("artifactId", app.artifactId)
        put("instanceId", app.instanceId)
        put("version", app.version)
        put("packageUrl", app.packageUrl)
        put("coverImage", app.coverImage)
        put("summary", app.summary)
        app.createTimeMillis?.let { put("createTime", it) }
        put("createTimeText", app.createTimeText ?: "")
        app.praiseCount?.let { put("praiseCount", it) }
        app.favoriteCount?.let { put("favoriteCount", it) }
        app.replyCount?.let { put("replyCount", it) }
        app.remixCount?.let { put("remixCount", it) }
        put("status", app.status)
        app.coverLocal?.let { put("coverLocal", it) }
        app.rawCard?.let { put("rawCard", it) }
    }

    /** 灵光闪应用链接清单.md — same sections as write_markdown(). */
    fun markdown(profile: ProfileData): String {
        val lines = ArrayList<String>()
        lines.add("# 灵光主页内容链接清单")
        lines.add("")
        lines.add("- 作者：**${profile.nickName}**")
        lines.add("- 用户 ID：`${profile.userId}`")
        lines.add("- 粉丝：${profile.fansCount} ｜ 关注：${profile.followCount}")
        lines.add("- 公开内容：**${profile.apps.size}** 条")
        lines.add("")
        lines.add("## 链接总表")
        lines.add("")
        lines.add("| # | 类型 | 名称 | 标题 | 发布时间 | 点赞 | 评论 | 收藏 | 直链 |")
        lines.add("|---|---|---|---|---|---|---|---|---|")
        for (a in profile.apps) {
            val link = if (a.packageUrl != null) "[打开](${a.packageUrl})" else "-"
            lines.add(
                "| ${a.index} | ${a.contentType} | ${a.appName} | ${a.title} " +
                    "| ${a.createTimeText} | ${a.praiseCount} | ${a.replyCount} " +
                    "| ${a.favoriteCount} | $link |",
            )
        }
        lines.add("")
        lines.add("## 纯链接列表")
        lines.add("")
        for (a in profile.apps) lines.add("${a.index}. ${a.appName} — ${a.packageUrl}")
        lines.add("")
        lines.add("## 逐条明细")
        lines.add("")
        for (a in profile.apps) {
            lines.add("### ${a.index}. ${a.appName}（${a.title}）")
            lines.add("")
            lines.add("- 类型：${a.contentType}")
            lines.add("- contentId：`${a.contentId}`")
            lines.add("- artifactId：`${a.artifactId}`")
            lines.add("- instanceId：`${a.instanceId}`")
            lines.add("- 版本：${a.version} ｜ 状态：${a.status}")
            lines.add("- 发布时间：${a.createTimeText}")
            lines.add(
                "- 互动：点赞 ${a.praiseCount} ｜ 评论 ${a.replyCount} ｜ " +
                    "收藏 ${a.favoriteCount} ｜ 复刻 ${a.remixCount}",
            )
            lines.add("- 直链：${a.packageUrl}")
            if (a.coverImage != null) lines.add("- 封面：${a.coverImage}")
            if (!a.summary.isNullOrBlank()) lines.add("- 简介：${a.summary.trim()}")
            lines.add("")
        }
        return lines.joinToString("\n")
    }

    /** apps.csv — same fields/order as the skill (UTF-8, header row). */
    fun csv(profile: ProfileData): String {
        fun cell(v: Any?): String {
            val s = when (v) {
                null -> ""
                else -> v.toString()
            }
            return if (s.any { it == ',' || it == '"' || it == '\n' }) {
                "\"" + s.replace("\"", "\"\"") + "\""
            } else s
        }
        fun row(a: ProfileApp): String {
            val values: Map<String, Any?> = mapOf(
                "index" to a.index, "contentType" to a.contentType,
                "contentId" to a.contentId, "appName" to a.appName,
                "title" to a.title, "artifactId" to a.artifactId,
                "instanceId" to a.instanceId, "version" to a.version,
                "status" to a.status, "packageUrl" to a.packageUrl,
                "coverImage" to a.coverImage, "coverLocal" to a.coverLocal,
                "createTimeText" to a.createTimeText,
                "praiseCount" to a.praiseCount, "replyCount" to a.replyCount,
                "favoriteCount" to a.favoriteCount,
                "remixCount" to a.remixCount, "summary" to a.summary,
            )
            return CSV_FIELDS.joinToString(",") { cell(values[it]) }
        }
        return (listOf(CSV_FIELDS.joinToString(",")) + profile.apps.map { row(it) })
            .joinToString("\n")
    }

    /** index.html — same static card grid as write_html(). */
    fun html(profile: ProfileData): String {
        fun esc(s: String?): String = (s ?: "")
            .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;")
        val cards = profile.apps.joinToString("\n") { a ->
            val cover = a.coverLocal ?: a.coverImage ?: ""
            val coverHtml = if (cover.isNotEmpty()) {
                """<img src="${esc(cover)}" alt="${esc(a.appName)}" loading="lazy">"""
            } else ""
            """
    <article class="card">
      <div class="cover">$coverHtml</div>
      <div class="body">
        <h3>${esc(a.appName)}</h3>
        <p class="title">${esc(a.title)}</p>
        <p class="meta">${esc(a.createTimeText)} · 赞 ${a.praiseCount} · 评 ${a.replyCount} · 藏 ${a.favoriteCount}</p>
        <p class="summary">${esc(a.summary?.trim())}</p>
        <a class="open" href="${esc(a.packageUrl)}" target="_blank" rel="noopener">打开应用 ↗</a>
      </div>
    </article>"""
        }
        return """<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(profile.nickName)} · 灵光内容索引</title>
<style>
  :root { --bg:#f6f4f8; --card:#fff; --text:#2b2433; --muted:#8a8296; --accent:#6c5ce7; }
  * { box-sizing:border-box; }
  body { margin:0; background:var(--bg); color:var(--text); font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif; }
  header { padding:28px 20px 12px; max-width:1080px; margin:0 auto; }
  header h1 { margin:0 0 6px; font-size:22px; }
  header p { margin:0; color:var(--muted); }
  .grid { display:grid; grid-template-columns:repeat(auto-fill,minmax(260px,1fr)); gap:16px; padding:20px; max-width:1080px; margin:0 auto; }
  .card { background:var(--card); border-radius:14px; overflow:hidden; box-shadow:0 2px 10px rgba(60,40,90,.08); }
  .cover img { width:100%; aspect-ratio:3/4; object-fit:cover; display:block; }
  .body { padding:14px 16px 16px; }
  h3 { margin:0 0 4px; font-size:16px; }
  .title { margin:0 0 8px; color:var(--muted); font-size:13px; }
  .meta { margin:0 0 8px; color:var(--muted); font-size:12px; }
  .summary { margin:0 0 12px; font-size:13px; line-height:1.6; display:-webkit-box; -webkit-line-clamp:3; -webkit-box-orient:vertical; overflow:hidden; }
  .open { color:var(--accent); text-decoration:none; font-size:13px; font-weight:600; }
</style>
</head>
<body>
<header>
  <h1>${esc(profile.nickName)} · 灵光内容索引</h1>
  <p>用户 ID：${esc(profile.userId)} ｜ 粉丝 ${profile.fansCount} ｜ 共 ${profile.apps.size} 条公开内容</p>
</header>
<main class="grid">
$cards
</main>
</body>
</html>"""
    }

    /** Cover filename rule (download_covers): 02-<sanitized id>.<ext>. */
    fun coverFileName(app: ProfileApp): String? {
        val url = app.coverImage ?: return null
        val ext = url.substringBefore('?').substringAfterLast('.', "")
            .let { if (it.isEmpty()) "jpg" else it }
        val base = sanitize(app.artifactId ?: app.contentId, "cover")
        return "%02d-%s.%s".format(app.index, base, ext)
    }

    fun sanitize(name: String?, fallback: String): String {
        val cleaned = (name ?: "").replace(Regex("[^\\w\\-]+"), "_").trim('_')
        return cleaned.ifEmpty { fallback }
    }

    /**
     * Download every cover into outDir/covers/ (fetch returns bytes or
     * null on failure — the app passes an OkHttp GET; failures leave
     * coverLocal empty, exactly like the skill). Returns the profile
     * with coverLocal filled in for the covers that landed.
     */
    fun downloadCovers(
        profile: ProfileData,
        outDir: File,
        fetch: (String) -> ByteArray?,
    ): ProfileData {
        val coverDir = File(outDir, "covers").apply { mkdirs() }
        val apps = profile.apps.map { app ->
            val fileName = coverFileName(app)
            if (app.coverImage == null || fileName == null) return@map app
            val bytes = runCatching { fetch(app.coverImage) }.getOrNull()
            if (bytes == null) return@map app
            File(coverDir, fileName).writeBytes(bytes)
            app.copy(coverLocal = "covers/$fileName")
        }
        return profile.copy(apps = apps)
    }

    /** Write the full export set into outDir (covers first, so the
     * other files can reference coverLocal paths). */
    fun exportAll(
        profile: ProfileData,
        outDir: File,
        fetch: (String) -> ByteArray?,
    ): ProfileData {
        outDir.mkdirs()
        val withCovers = downloadCovers(profile, outDir, fetch)
        File(outDir, "apps.json").writeText(appsJson(withCovers), Charsets.UTF_8)
        File(outDir, "灵光闪应用链接清单.md").writeText(markdown(withCovers), Charsets.UTF_8)
        File(outDir, "apps.csv").writeText(csv(withCovers), Charsets.UTF_8)
        File(outDir, "index.html").writeText(html(withCovers), Charsets.UTF_8)
        return withCovers
    }

    /**
     * Followed authors (v1.2.0): apps the author published since the
     * last visit — compare by contentId (fall back to packageUrl).
     * New = present now, absent from the known id set.
     */
    object AuthorFollow {
        fun newApps(knownIds: Set<String>, apps: List<ProfileApp>): List<ProfileApp> =
            apps.filter { app ->
                val id = app.contentId ?: app.packageUrl ?: return@filter false
                id !in knownIds
            }

        fun knownIds(apps: List<ProfileApp>): Set<String> =
            apps.mapNotNull { it.contentId ?: it.packageUrl }.toSet()
    }
}
