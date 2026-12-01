package com.lingguang.toolkit.core.extract

import java.io.File

/**
 * Kotlin port of scripts/localize_offline.py + the index building in
 * scripts/fix_index.py / extract_curl.py.
 *
 * Localise: rewrite still-literal remote URLs in .js/.css/.html to
 * "./<local dest>" using the .extract_state.json map, keeping .orig
 * backups; then the hardcoded main/base replacements. The desktop
 * localizer also downloads an unrelated AMap label icon when it is
 * missing — that step is deliberately NOT ported (it is a known wart:
 * the icon is unrelated to most bundles; see the skill's open items).
 */
object BundleFinishing {
    private val MEDIA_EXTS = setOf(
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg",
        ".mp3", ".wav", ".ogg", ".m4a", ".mp4", ".webm",
    )

    // app1 main-JS audio URLs (document-relative, so ./file works)
    private val MAIN_REPLACEMENTS = mapOf(
        "https://mdn.alipayobjects.com/asap_serivce/uri/file/as/mouse-click-290204.1770035062038.mp3" to "./mouse-click-290204.1770035062038.mp3",
        "https://mdn.alipayobjects.com/asap_serivce/uri/file/as/water-drops-6223.1770035057785.mp3" to "./water-drops-6223.1770035057785.mp3",
        "https://mdn.alipayobjects.com/asap_serivce/uri/file/as/heartbeat-sound-effects-for-you-122458.1770035046917.mp3" to "./heartbeat-sound-effects-for-you-122458.1770035046917.mp3",
        "https://mdn.alipayobjects.com/emerald/afts/file/cZ-MQIF7da0AAAAAgCAAAAgAcxjvAQBr" to "./emerald-bg.mp3",
    )

    // shared Lingguang runtime in base.js (fallback/mock URLs only)
    private val BASE_REPLACEMENTS = mapOf(
        "https://mdn.alipayobjects.com/asap_serivce/uri/file/as/yequ.hexin.mp3" to "./yequ.hexin.mp3",
        "https://gw.alipayobjects.com/render/p/yuyan/180023180034745799/assets/image.jpg" to "./image.jpg",
        "https://mdn.alipayobjects.com/huamei_mrdrkc/afts/img/MyIgSqfeBVMAAAAAQEAAAAgADnRDAQFr/original" to "./amap-label-icon.svg",
        "https://webapi.amap.com/loader.js" to "./loader.js",
    )

    private val GENERIC_EXCLUDE_NAMES = setOf("index-original.html", "_meta.json", "_api.json", "index.html")
    private val GENERIC_SUFFIXES = setOf("js", "css", "html")

    /** Returns "<generic> generic + <hardcoded> hardcoded replacements". */
    fun localize(outDir: File, urlToDest: Map<String, String>): String {
        var genericTotal = 0
        val targets = outDir.walkTopDown().filter { it.isFile }
            .filter { it.extension.lowercase() in GENERIC_SUFFIXES }
            .filter { !it.name.endsWith(".orig") && it.name !in GENERIC_EXCLUDE_NAMES }
            .sorted().toList()
        for (path in targets) {
            var s = runCatching { path.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            var new = s
            var n = 0
            for ((url, dest) in urlToDest) {
                if (url in new && File(outDir, dest).isFile) {
                    new = new.replace(url, "./$dest")
                    n++
                }
            }
            // fallback for downloads never recorded in state
            for (m in Regex("""([A-Za-z_$][\w$]*)\s*:\s*["'](https?://[^"']+)["']""").findAll(new)) {
                val key = m.groupValues[1]
                val url = m.groupValues[2]
                if (url in urlToDest || url !in new) continue
                val dest = resolveByKey(outDir, key) ?: continue
                new = new.replace(url, "./$dest")
                n++
            }
            if (n > 0) {
                val orig = File(path.parentFile, path.name + ".orig")
                if (!orig.exists()) path.copyTo(orig)
                path.writeText(new, Charsets.UTF_8)
                genericTotal += n
            }
        }
        var total = 0
        for (js in File(outDir, "assets").listFiles { f -> f.name.startsWith("index-") && f.extension == "js" } ?: emptyArray()) {
            total += rewrite(js, MAIN_REPLACEMENTS)
        }
        total += rewrite(File(outDir, "base.js"), BASE_REPLACEMENTS)
        return "$genericTotal generic + $total hardcoded replacements"
    }

    private fun rewrite(path: File, replacements: Map<String, String>): Int {
        if (!path.exists()) return 0
        val orig = File(path.parentFile, path.name + ".orig")
        if (!orig.exists()) path.copyTo(orig)
        var s = runCatching { path.readText(Charsets.UTF_8) }.getOrNull() ?: return 0
        var n = 0
        for ((old, new) in replacements) {
            if (old in s) {
                s = s.replace(old, new)
                n++
            }
        }
        path.writeText(s, Charsets.UTF_8)
        return n
    }

    private fun resolveByKey(outDir: File, key: String): String? {
        val cands = ArrayList<Tuple4>()
        outDir.walkTopDown().filter { it.isFile }.forEach { p ->
            if (p.name.endsWith(".orig")) return@forEach
            if (p.nameWithoutExtension != key) return@forEach
            val rel = p.relativeTo(outDir).invariantSeparatorsPath
            val media = if (".${p.extension.lowercase()}" in MEDIA_EXTS) 0 else 1
            val inAssets = if (rel.startsWith("assets/")) 0 else 1
            cands.add(Tuple4(media, inAssets, rel.length, rel))
        }
        if (cands.isEmpty()) return null
        cands.sortWith(compareBy({ it.a }, { it.b }, { it.c }))
        val best = cands[0]
        if (cands.size > 1 && cands[1].a == best.a && cands[1].b == best.b) return null
        return best.d
    }

    private data class Tuple4(val a: Int, val b: Int, val c: Int, val d: String)

    // ---- index.html ----------------------------------------------------
    /** Standard (Vite) local index — same template as extract_curl.py. */
    fun buildStandardIndex(outDir: File, meta: ShareMeta, mainJs: String, mainCss: String) {
        val origHtml = File(outDir, "index-original.html").readText(Charsets.UTF_8)
        fun grab(pat: String, default: String = ""): String =
            Regex(pat, RegexOption.DOT_MATCHES_ALL).find(origHtml)?.groupValues?.getOrNull(1) ?: default
        val manifest = grab("""<script id="app-manifest" type="application/json">\s*(.*?)\s*</script>""")
        val title = grab("""<title>(.*?)</title>""", meta.appName ?: "")
        val aid = grab("""window\.artifactId\s*=\s*"([^"]+)"""", meta.artifactId ?: "")
        val aver = grab("""window\.artifactVersion\s*=\s*"([^"]+)"""", meta.version ?: "1")
        val tid = grab("""window\.trace_id\s*=\s*"([^"]+)"""")
        val miLink = if (File(outDir, "material-icons.css").exists())
            """<link href="material-icons.css" rel="stylesheet" crossorigin="anonymous">""" + "\n" else ""
        val html = """<!DOCTYPE html>
<html data-framework="react" data-version="12" data-localstorage-bridge="kv-v1">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0, user-scalable=no, viewport-fit=cover">
<title>$title</title>
<script>window.injectInfo = { env: "PROD" };</script>
<script>window.publicPath = "./";</script>
<script id="app-manifest" type="application/json">
$manifest
</script>
<base href="./">
${miLink}<script defer src="base.js"></script>
<script type="module" crossorigin src="./$mainJs"></script>
<link rel="stylesheet" crossorigin href="./$mainCss">
<script>
window.artifactId = "$aid";
window.artifactVersion = "$aver";
window.trace_id = "$tid";
</script>
</head>
<body>
<div id="root"></div>
</body>
</html>"""
        File(outDir, "index.html").writeText(html, Charsets.UTF_8)
        writeStartScripts(outDir)
    }

    /** Gameagent local index — transform of index-original.html (fix_index.py). */
    fun buildGameagentIndex(outDir: File, urlToDest: Map<String, String>) {
        var html = File(outDir, "index-original.html").readText(Charsets.UTF_8)
        html = Regex("""<meta[^>]*http-equiv=["']Content-Security-Policy["'][^>]*>\n?""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .replace(html, "")
        html = Regex("""window\.publicPath\s*=\s*"[^"]*"""").replace(html, """window.publicPath = "./"""")
        val mapping = urlToDest.mapValues { "./${it.value}" }
        html = Regex("""(src|href)\s*=\s*(["'])([^"']+)\2""").replace(html) { m ->
            val url = m.groupValues[3]
            val local = mapping[url]
            if (local != null) "${m.groupValues[1]}=${m.groupValues[2]}$local${m.groupValues[2]}" else m.value
        }
        File(outDir, "index.html").writeText(html, Charsets.UTF_8)
        writeStartScripts(outDir)
    }

    private fun writeStartScripts(outDir: File) {
        File(outDir, "start.sh").writeText("#!/bin/bash\npython3 -m http.server 8080\n", Charsets.UTF_8)
        File(outDir, "start.bat").writeText("@echo off\npython -m http.server 8080\n", Charsets.UTF_8)
    }

    // ---- report --------------------------------------------------------
    fun buildReport(
        outDir: File,
        meta: ShareMeta,
        structure: String,
        downloaded: Int,
        downloadedBytes: Long,
        skipped: Int,
        sniffed: Map<String, String>,
        sniffFailed: List<Map<String, String>>,
    ): String {
        val files = outDir.walkTopDown().filter { it.isFile }.sorted().toList()
        val total = files.sumOf { it.length() }
        val sb = StringBuilder()
        sb.appendLine("# ${meta.appName} — 提取报告")
        sb.appendLine()
        sb.appendLine("- 分享标题：${meta.shareTitle}")
        sb.appendLine("- 分享链接：${meta.shareUrl}")
        sb.appendLine("- 应用名：${meta.appName}")
        sb.appendLine("- contentId：${meta.contentId}")
        sb.appendLine("- artifactId：${meta.artifactId}")
        sb.appendLine("- 版本：${meta.version}")
        sb.appendLine("- 作者：${meta.author}")
        sb.appendLine("- packageUrl：${meta.packageUrl}")
        sb.appendLine("- 本次下载：$downloaded 个文件（${downloadedBytes / 1024} KB），跳过已下载：$skipped 个文件")
        sb.appendLine("- 结构类型：$structure")
        sb.appendLine("- prompt：${meta.prompt}")
        sb.appendLine("- summary：${meta.summary}")
        sb.appendLine("- appDesc：${meta.appDesc}")
        sb.appendLine()
        sb.appendLine("## 文件（共 ${files.size} 个，${total / 1024} KB）")
        for (f in files) sb.appendLine("- ${f.relativeTo(outDir).invariantSeparatorsPath}")
        if (sniffed.isNotEmpty() || sniffFailed.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("## 无后缀资源嗅探")
            for ((u, dest) in sniffed) sb.appendLine("- $u -> $dest")
            for (item in sniffFailed) sb.appendLine("- 未识别（需手动补下）：${item["url"]}（${item["reason"]}）")
        }
        sb.appendLine()
        sb.appendLine("## 本地运行")
        sb.appendLine("```")
        sb.appendLine("cd 本目录")
        sb.appendLine("./start.sh")
        sb.appendLine("# 或 python3 -m http.server 8080")
        sb.appendLine("```")
        sb.appendLine("访问 http://localhost:8080")
        sb.appendLine()
        sb.appendLine("注意：这是编译后的前端构建产物，不是原始工程；依赖灵光在线 API / 原生能力的功能在本地可能无法完整运行。仅供个人学习、备份自己有权获取的内容。")
        return sb.toString()
    }
}
