package com.lingguang.toolkit.core.extract

import java.io.File

/**
 * `webapp.*` bridge-reference scan (v1.13.0) — the guard for the
 * deliberately omitted JS bridge.
 *
 * The old binary shell exposed a `webapp` JS interface (~100
 * methods: fetch, notify, file I/O, floating window, …) that the
 * source-built shell does NOT replicate (docs/shell-spec.md). A
 * bundle that calls `webapp.*` would ship a game whose bridge calls
 * throw at runtime — so the packager must warn, loudly, and the
 * self-check must fail the bundle, instead of silently shipping a
 * broken game.
 *
 * Pure JVM, no Android APIs. Scans the bundle's HTML/JS text files
 * for `webapp.<method>` references and reports the total count, the
 * distinct method names, and the first few call sites (file, line,
 * snippet). Heuristic, fail-safe by design: a match inside a comment
 * or a string literal still counts — a false warning is cheaper than
 * a silently broken game. Matches that are clearly not calls are
 * excluded: `foo.webapp.bar` (a property chain) and `/webapp.foo`
 * (a URL path) do not count.
 */
object WebappBridgeScan {

    data class Site(
        /** Path relative to the scanned bundle dir. */
        val file: String,
        val line: Int,
        val method: String,
        /** The source line, trimmed to ~120 chars around the match. */
        val snippet: String,
    )

    data class Result(
        val total: Int,
        /** Distinct bridge methods referenced, in first-seen order. */
        val methods: List<String>,
        /** First [maxSites] call sites, in deterministic file order. */
        val sites: List<Site>,
    ) {
        val hasRefs: Boolean get() = total > 0

        /**
         * The one-line warning the packager logs and the job record
         * carries — named, with the count, the methods, and the
         * first call sites. Null when the bundle is clean.
         */
        fun warningLine(): String? {
            if (!hasRefs) return null
            val siteText = sites.joinToString("；") { "${it.file}:${it.line} ${it.method}()" }
            return "警告：素材包调用了旧壳的 webapp 桥接共 $total 处" +
                "（${methods.joinToString("、")}），新壳没有这个桥接，" +
                "打出来的游戏这些功能会失效：$siteText"
        }
    }

    /** `webapp.<method>` not preceded by a word char, `$`, or `.`/`/`. */
    private val REF = Regex("""(?<![\w$./])webapp\.([A-Za-z_$][A-Za-z0-9_$]*)""")

    /** Text files that can call the bridge. CSS cannot; JSON cannot. */
    private val SCAN_EXTS = setOf("html", "htm", "js", "mjs")

    fun scan(bundleDir: File, maxSites: Int = 5): Result {
        if (!bundleDir.isDirectory) return Result(0, emptyList(), emptyList())
        val files = bundleDir.walkTopDown()
            .filter { it.isFile && it.extension.lowercase() in SCAN_EXTS }
            .map { it.relativeTo(bundleDir).invariantSeparatorsPath to it }
            .sortedBy { it.first }
            .toList()
        var total = 0
        val methods = ArrayList<String>()
        val sites = ArrayList<Site>()
        for ((rel, file) in files) {
            val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            // Line starts, for line numbers without splitting the file.
            val lineStarts = ArrayList<Int>().apply {
                add(0)
                var i = text.indexOf('\n')
                while (i >= 0) {
                    add(i + 1)
                    i = text.indexOf('\n', i + 1)
                }
            }
            for (m in REF.findAll(text)) {
                total++
                val method = m.groupValues[1]
                if (method !in methods) methods.add(method)
                if (sites.size < maxSites) {
                    val lineNo = lineStarts.binarySearch(m.range.first).let { idx ->
                        if (idx >= 0) idx + 1 else -idx - 1
                    }
                    val lineStart = lineStarts[lineNo - 1]
                    val lineEnd = text.indexOf('\n', m.range.first).takeIf { it >= 0 } ?: text.length
                    val rawLine = text.substring(lineStart, lineEnd)
                    val snippet = if (rawLine.length <= 120) rawLine.trim()
                    else {
                        val at = (m.range.first - lineStart).coerceIn(0, rawLine.length)
                        val from = maxOf(0, at - 40)
                        rawLine.substring(from, minOf(rawLine.length, from + 120)).trim()
                    }
                    sites.add(Site(rel, lineNo, method, snippet))
                }
            }
        }
        return Result(total, methods, sites)
    }
}
