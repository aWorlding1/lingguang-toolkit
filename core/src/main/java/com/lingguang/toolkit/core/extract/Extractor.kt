package com.lingguang.toolkit.core.extract

import java.io.File
import java.net.URI
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Kotlin port of scripts/extract_curl.py (+ the localize/fix_index steps
 * it runs afterwards). Same behaviour, same file layout, so a bundle
 * extracted on the phone is byte-equivalent in structure to a desktop
 * extraction and feeds the same packager.
 *
 * Pipeline:
 *  1. queryShareInfo (or profile card) -> packageUrl + metadata
 *  2. GET packageUrl index.html -> <base href>, initial asset URLs
 *  3. download them, then 2 scan rounds over .js/.css/.json for more
 *     assets (incl. `new URL(..., import.meta.url)`, imports, url(),
 *     quoted media/font literals, poster/srcset)
 *  4. extensionless URLs are sniffed by magic bytes -> assets/<stem>.<ext>
 *  5. HTML-404 bodies saved as binary assets are dropped
 *  6. localise (rewrite remote URLs to ./local paths, .orig backups)
 *  7. rebuild a faithful local index.html (standard or gameagent)
 */
class Extractor(
    private val client: OkHttpClient = defaultClient(),
    private val progress: (String) -> Unit = {},
) {
    companion object {
        const val API_URL = "https://cognihome.lingguang.com/share/queryShareInfo.json"
        const val WEB_ORIGIN = "https://www.lingguang.com"
        const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        /**
         * The dispatcher caps match the download thread pool: OkHttp's
         * per-host limit is only enforced for async calls, and this
         * extractor drives synchronous calls from its own pool, so the
         * pool size is the real concurrency control — the dispatcher is
         * set to the same number so no path can exceed it. Connection
         * pooling is OkHttp's default (keep-alive reuse across the run).
         */
        fun defaultClient(threads: Int = 8): OkHttpClient {
            val dispatcher = Dispatcher().apply {
                maxRequests = threads
                maxRequestsPerHost = threads
            }
            return OkHttpClient.Builder()
                .dispatcher(dispatcher)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        val ASSET_EXTS = setOf(
            ".js", ".css", ".woff2", ".woff", ".ttf", ".otf", ".eot",
            ".png", ".jpg", ".jpeg", ".svg", ".webp", ".mp3", ".mp4",
            ".wav", ".ogg", ".m4a", ".flac", ".aac", ".json", ".mjs",
        )
    }

    data class StateEntry(val dest: String, val size: Long)

    data class ExtractionResult(
        val outDir: File,
        val meta: ShareMeta,
        val fileCount: Int,
        val totalBytes: Long,
        val downloaded: Int,
        val downloadedBytes: Long,
        val skipped: Int,
        val sniffFailed: List<Map<String, String>>,
        /** Per-phase timings in ms: index, downloads, scan, localize, total. */
        val phaseMillis: Map<String, Long> = emptyMap(),
    )

    // ---- per-run state -------------------------------------------------
    private lateinit var outDir: File
    private val state = LinkedHashMap<String, StateEntry>()
    private val destToUrl = LinkedHashMap<String, String>() // absolute local path -> url
    private val downloaded = LinkedHashMap<String, String>() // url -> absolute local path
    private val sniffed = LinkedHashMap<String, String>() // url -> dest relpath
    private val sniffFailed = ArrayList<Map<String, String>>()
    private val sniffTried = HashSet<String>()
    private val coverage = LinkedHashMap<String, Int>()
    private var downloadedCount = 0
    private var downloadedBytes = 0L
    private var skippedCount = 0
    private var skippedBytes = 0L

    // ---- API -----------------------------------------------------------
    // Bug A (v1.1.0): both entry points clean the input FIRST
    // (LinkCleaner) and rebuild every header from the cleaned id only.
    // The v1.0.0 bug was putting the raw pasted share message into the
    // Referer header, which OkHttp rejects ("Unexpected char 0x590d at 0
    // in Referer value"). No raw user input ever reaches a header now;
    // HttpHeaders.sanitize is the second line of defence.

    /** Test-visible: the exact request queryShareInfo sends (headers included). */
    internal fun shareInfoRequest(shareUrl: String, shareId: String): Request {
        val body = """{"shareId":"$shareId"}"""
        return Request.Builder().url(API_URL)
            .header("User-Agent", HttpHeaders.sanitize(UA))
            .header("Referer", HttpHeaders.sanitize(LinkCleaner.shareUrl(shareId)))
            .header("Origin", HttpHeaders.sanitize(WEB_ORIGIN))
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
    }

    /** Accepts a clean share URL, a bare CONTENT- token, or raw pasted text. */
    fun queryShareInfo(shareUrlOrToken: String): ShareMeta {
        val clean = LinkCleaner.clean(shareUrlOrToken)
        require(clean.kind == LinkCleaner.Kind.SINGLE) {
            "这是作者主页链接，请用作者主页流程提取"
        }
        val shareUrl = clean.cleanUrl
        val shareId = clean.id
        val req = shareInfoRequest(shareUrl, shareId)
        val respBody = executeWithRetry(req) ?: throw LingguangApi.ApiException("API call failed: $API_URL")
        return LingguangApi.parseShareResponse(respBody, shareUrl, shareId)
    }

    /** Accepts a clean profile URL, a bare USER_PROFILE- token, or raw pasted text. */
    fun fetchProfile(shareUrlOrToken: String): ProfileData {
        val clean = LinkCleaner.clean(shareUrlOrToken)
        require(clean.kind == LinkCleaner.Kind.PROFILE) {
            "这不是作者主页链接，请粘贴 USER_PROFILE-… 或主页链接"
        }
        val token = clean.id
        val body = """{"shareId":"$token"}"""
        val req = Request.Builder().url(API_URL)
            .header("User-Agent", HttpHeaders.sanitize(UA))
            .header("Referer", HttpHeaders.sanitize(clean.cleanUrl))
            .header("Origin", HttpHeaders.sanitize(WEB_ORIGIN))
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val respBody = executeWithRetry(req) ?: throw LingguangApi.ApiException("API call failed: $API_URL")
        return LingguangApi.parseProfileResponse(respBody)
    }

    // ---- extraction ----------------------------------------------------
    /** Single-link flow: meta already resolved via queryShareInfo. */
    fun extract(meta: ShareMeta, outDir: File, threads: Int = 8): ExtractionResult {
        val packageUrl = meta.packageUrl ?: throw IllegalArgumentException("no packageUrl in meta")
        return extractInternal(meta, packageUrl, outDir, threads)
    }

    /** Profile flow: the card's packageUrl is used directly — a profile
     * card's contentId is NOT a shareId (verified: queryShareInfo returns
     * SHARE_CONTENT_INVALID for it), so no API call is made here. */
    fun extractFromProfileApp(app: ProfileApp, outDir: File, threads: Int = 8): ExtractionResult {
        val packageUrl = app.packageUrl ?: throw IllegalArgumentException("no packageUrl for ${app.appName}")
        val meta = ShareMeta(
            shareUrl = "https://www.lingguang.com/share/${app.contentId}",
            shareId = app.contentId ?: "",
            shareTitle = app.title,
            contentId = app.contentId,
            contentType = app.contentType,
            appName = app.appName,
            packageUrl = packageUrl,
            version = app.version,
            artifactId = app.artifactId,
            prompt = null,
            summary = app.summary,
            appDesc = null,
            mainScript = null,
            author = null,
            instanceId = app.instanceId,
        )
        return extractInternal(meta, packageUrl, outDir, threads)
    }

    private fun extractInternal(meta0: ShareMeta, packageUrl: String, outDir: File, threads: Int): ExtractionResult {
        val tTotal = System.nanoTime()
        val phases = LinkedHashMap<String, Long>()
        fun mark(name: String, startNanos: Long) {
            phases[name] = (phases[name] ?: 0L) + (System.nanoTime() - startNanos) / 1_000_000
        }
        outDir.mkdirs()
        this.outDir = outDir
        loadState()
        var meta = meta0

        // ONE download pool for the whole run (v1.2.0): previously a new
        // pool was created per downloadAll() call. The pool is also the
        // concurrency control (see defaultClient's dispatcher note).
        val pool = Executors.newFixedThreadPool(threads)
        // URLs already submitted to the pool in this run (dedupe for the
        // streaming scan below — discovery and completion race).
        val submitted = Collections.synchronizedSet(HashSet<String>())
        val pending = Collections.synchronizedList(ArrayList<java.util.concurrent.Future<*>>())
        fun submitDownload(url: String, origin: File?) {
            if (!submitted.add(url)) return
            pending.add(pool.submit { dl(url, origin) })
        }
        fun drainPending() {
            val waiting = ArrayList(pending)
            pending.clear()
            waiting.forEach { runCatching { it.get() } }
        }
        try {
        // 2. index.html
        val tIndex = System.nanoTime()
        val pkgHtml = httpGetString(packageUrl) ?: throw IllegalStateException("packageUrl fetch failed: $packageUrl")
        File(outDir, "index-original.html").writeText(pkgHtml, Charsets.UTF_8)
        val baseHref = Regex("""<base href="([^"]+)"""").find(pkgHtml)?.groupValues?.get(1)
            ?: packageUrl.substringBeforeLast("/") + "/"
        progress("base_href=$baseHref")
        mark("index", tIndex)

        val urls = LinkedHashSet<String>()
        Regex("""(?:src|href)="([^"]+)"""").findAll(pkgHtml).forEach { m ->
            val src = m.groupValues[1]
            if (!src.startsWith("data:") && !src.startsWith("#")) urls.add(resolve(baseHref, src))
        }
        Regex("""https?://[^\s"'<>]+""").findAll(pkgHtml).forEach { m ->
            val u = m.value
            if (ASSET_EXTS.any { u.endsWith(it) }) urls.add(u)
        }
        Regex("""poster\s*=\s*["']([^"']+)["']""").findAll(pkgHtml).forEach { m ->
            val u = m.groupValues[1]
            if (!u.startsWith("data:")) urls.add(resolve(baseHref, u))
        }
        Regex("""srcset\s*=\s*["']([^"']+)["']""").findAll(pkgHtml).forEach { m ->
            val first = m.groupValues[1].split(",")[0].trim().split(" ")[0]
            if (first.isNotEmpty() && !first.startsWith("data:")) urls.add(resolve(baseHref, first))
        }
        progress("index urls: ${urls.size}")
        val tDl0 = System.nanoTime()
        urls.forEach { submitDownload(it, null) }
        drainPending()
        mark("downloads", tDl0)
        saveState()

        // 3. scan rounds — streaming (v1.2.0): newly discovered assets
        // are submitted to the download pool AS THEY ARE FOUND, instead
        // of waiting for the whole round's scan to finish. Round 0's
        // downloads therefore overlap round 1's discovery.
        for (round in 0 until 2) {
            val tScan = System.nanoTime()
            val (newUrls, noextUrls, roundStats) = scanRound(baseHref) { url, origin ->
                submitDownload(url, origin)
            }
            mark("scan", tScan)
            progress("round $round: ${newUrls.size} new asset urls $roundStats noext=${noextUrls.size}")
            val tDl = System.nanoTime()
            drainPending()
            mark("downloads", tDl)
            if (newUrls.isEmpty() && noextUrls.isEmpty()) break
            for ((url, _) in noextUrls) sniffDownload(url)
            saveState()
        }

        // 4. structure + local index
        val tLoc = System.nanoTime()
        val jsFiles = outDir.walkTopDown().filter { it.isFile && it.extension.equals("js", true) }
            .map { it.relativeTo(outDir).invariantSeparatorsPath }.sorted().toList()
        val cssFiles = outDir.walkTopDown().filter { it.isFile && it.extension.equals("css", true) }
            .map { it.relativeTo(outDir).invariantSeparatorsPath }.sorted().toList()
        val baseJs = if (File(outDir, "base.js").exists()) "base.js" else null
        val mainJs = jsFiles.firstOrNull { it.contains("assets/index-") && it.endsWith(".js") }
        val mainCss = cssFiles.firstOrNull { it.contains("assets/index-") && it.endsWith(".css") }
        val isGameagent = File(outDir, "gameagent-framework.js").exists() ||
            (File(outDir, "main.js").exists() && File(outDir, "game").isDirectory)
        val structure = if (isGameagent) "gameagent" else "standard"
        meta = meta.copy(structure = structure)
        writeMeta(meta)
        progress("structure=$structure base_js=$baseJs main_js=$mainJs main_css=$mainCss")
        if (baseJs != null && mainJs != null && mainCss != null) {
            BundleFinishing.buildStandardIndex(outDir, meta, mainJs, mainCss)
        } else if (structure == "gameagent") {
            BundleFinishing.buildGameagentIndex(outDir, state.mapValues { it.value.dest })
        } else {
            progress("WARNING: no main script/style found; index.html not rebuilt")
        }

        // 5. localise
        val loc = BundleFinishing.localize(outDir, state.mapValues { it.value.dest })
        mark("localize", tLoc)

        saveState()
        writeCoverage(threads)
        val report = BundleFinishing.buildReport(outDir, meta, structure, downloadedCount, downloadedBytes, skippedCount, sniffed, sniffFailed)
        File(outDir, "提取报告.md").writeText(report, Charsets.UTF_8)
        val files = outDir.walkTopDown().filter { it.isFile }.toList()
        val total = files.sumOf { it.length() }
        phases["total"] = (System.nanoTime() - tTotal) / 1_000_000
        progress("[DONE] ${outDir.name} ${files.size} files, ${total / 1024} KB (localise: $loc) phases=$phases")
        return ExtractionResult(outDir, meta, files.size, total, downloadedCount, downloadedBytes, skippedCount, sniffFailed, phases)
        } finally {
            pool.shutdown()
            pool.awaitTermination(10, TimeUnit.MINUTES)
        }
    }

    // ---- scanning ------------------------------------------------------
    private data class ScanOutcome(
        val newUrls: LinkedHashMap<String, File>,
        val noextUrls: LinkedHashMap<String, File>,
        val stats: Map<String, Int>,
    )

    private fun scanRound(
        baseHref: String,
        onDiscovered: (String, File) -> Unit = { _, _ -> },
    ): ScanOutcome {
        val extAlt = """(?:js|css|mjs|json|woff2?|ttf|otf|eot|png|jpe?g|svg|webp|mp3|mp4|wav|ogg|m4a|flac|aac)"""
        val patterns = listOf(
            Triple("abs_url", Regex("""https?://[^\s"'<>)]+"""), true),
            Triple("assets_rel", Regex("""["']((?:assets/|./assets/)[^"']+)["']"""), false),
            Triple("css_url", Regex("""url\(([^)]+)\)"""), false),
            Triple("import_meta_url", Regex("""new URL\("([^"]+)",\s*import\.meta\.url\)"""), false),
            Triple("dynamic_import", Regex("""import\s*\(\s*["']([^"']+)["']\s*\)"""), true),
            Triple("static_import_from", Regex("""from\s*["']([^"']+)["']"""), true),
            Triple("static_import_bare", Regex("""import\s*["']([^"']+)["']"""), true),
            Triple("quoted_asset", Regex("""["']([^"']+\.$extAlt)(?:[?#][^"']*)?["']"""), true),
            Triple("video_poster", Regex("""poster\s*=\s*["']([^"']+)["']"""), false),
        )
        val newUrls = LinkedHashMap<String, File>()
        val noextUrls = LinkedHashMap<String, File>()
        val roundStats = LinkedHashMap<String, Int>()
        val destToUrlNow = HashMap(destToUrl)
        downloaded.forEach { (u, p) -> destToUrlNow[p] = u }
        val files = outDir.walkTopDown().filter { it.isFile }.toList()
            .filter { it.extension.lowercase() in setOf("js", "css", "json") }
            .filter { !it.name.startsWith("_") && it.name != ".extract_state.json" }
            .sorted()
        for (p in files) {
            val txt = try {
                p.readText(Charsets.UTF_8)
            } catch (_: Exception) {
                continue
            }
            val originUrl = destToUrlNow[p.absolutePath]
                ?: resolve(baseHref, p.relativeTo(outDir).invariantSeparatorsPath)
            for ((name, pat, needExt) in patterns) {
                for (m in pat.findAll(txt)) {
                    var u = if (m.groupValues.size > 1) m.groupValues[1] else m.value
                    u = u.trim().trim('"', '\'', ' ')
                    if (name == "abs_url") u = u.trimEnd(',', '"', ';')
                    if (u.isEmpty() || u.startsWith("data:") || "\${" in u) continue
                    val full = when {
                        u.startsWith("http://") || u.startsWith("https://") -> u
                        u.startsWith("//") -> "https:$u"
                        else -> resolve(originUrl, u)
                    }
                    val scheme = runCatching { URI(full).scheme }.getOrNull()
                    if (scheme != "http" && scheme != "https") continue
                    val pathNoQuery = full.substringBefore('?').substringBefore('#')
                    val hasExt = ASSET_EXTS.any { pathNoQuery.lowercase().endsWith(it) }
                    if (needExt && !hasExt) {
                        if (name == "abs_url" && p.extension.equals("js", true)) {
                            val npath = runCatching { URI(full).path }.getOrNull() ?: ""
                            if (npath.isNotEmpty() && !npath.endsWith("/") &&
                                full !in downloaded && full !in noextUrls && full !in sniffTried
                            ) {
                                noextUrls[full] = p
                                roundStats["noext_url"] = (roundStats["noext_url"] ?: 0) + 1
                                coverage["noext_url"] = (coverage["noext_url"] ?: 0) + 1
                            }
                        }
                        continue
                    }
                    if (full in downloaded || full in newUrls) continue
                    newUrls[full] = p
                    roundStats[name] = (roundStats[name] ?: 0) + 1
                    coverage[name] = (coverage[name] ?: 0) + 1
                    // Streaming (v1.2.0): hand the URL to the download
                    // pool NOW instead of waiting for the round to end.
                    onDiscovered(full, p)
                }
            }
        }
        return ScanOutcome(newUrls, noextUrls, roundStats)
    }

    // ---- downloading ---------------------------------------------------
    // NOTE (v1.2.0): downloadAll() is gone — extractInternal owns ONE pool
    // for the whole run and submits through submitDownload(); scan rounds
    // stream newly found URLs into that pool as they are discovered.

    /** Download one URL to its bundle-relative destination (or null). */
    private fun dl(url: String, originPath: File?): File? {
        if ("\${" in url || "\$ {" in url) return null
        val baseHref = currentBaseHref()
        val rel: String? = when {
            baseHref.isNotEmpty() && url.startsWith(baseHref) -> url.substring(baseHref.length)
            originPath != null -> {
                val oUrl = urlOfLocal(originPath)
                if (oUrl != null) {
                    val odir = oUrl.substringBeforeLast("/") + "/"
                    if (url.startsWith(odir)) {
                        val parentRel = originPath.parentFile?.relativeTo(outDir)?.invariantSeparatorsPath ?: ""
                        val rest = url.substring(odir.length)
                        if (parentRel.isEmpty() || parentRel == ".") rest else "$parentRel/$rest"
                    } else null
                } else null
            }
            else -> null
        } ?: URI(url).path.substringAfterLast('/').ifEmpty { "index" }
        if (rel.isNullOrEmpty() || rel.endsWith("/")) return null
        val dest = File(outDir, rel)
        if (download(url, dest)) {
            // drop 404 HTML pages saved as binary assets
            val head = runCatching { dest.readBytes().take(500).toByteArray() }.getOrNull()
            if (head != null) {
                val low = head.toString(Charsets.UTF_8).trimStart().lowercase()
                val isHtml404 = low.startsWith("<!doctype html") || "404 not found" in low || low.startsWith("<h1>404")
                if (isHtml404 && !dest.extension.equals("html", true)) {
                    progress("[DROP 404] $dest")
                    dest.delete()
                    synchronized(state) { state.remove(url) }
                    return null
                }
            }
            downloaded[url] = dest.absolutePath
            return dest
        }
        return null
    }

    private fun currentBaseHref(): String {
        // base href is re-derived from index-original.html each call
        // (cheap, and correct on resume runs too).
        val orig = File(outDir, "index-original.html")
        val html = runCatching { orig.readText(Charsets.UTF_8) }.getOrNull() ?: return ""
        return Regex("""<base href="([^"]+)"""").find(html)?.groupValues?.get(1) ?: ""
    }

    private fun urlOfLocal(path: File): String? {
        val m = HashMap(destToUrl)
        downloaded.forEach { (u, p) -> m[p] = u }
        return m[path.absolutePath]
    }

    /** GET with resume/skip logic; returns true on success (or skip). */
    private fun download(url: String, dest: File): Boolean {
        dest.parentFile?.mkdirs()
        if (dest.exists() && dest.length() > 0) {
            val size = dest.length()
            val known = synchronized(state) { state[url]?.size }
            if (known != null && known == size) {
                skippedCount++; skippedBytes += size
                return true
            }
            val remote = remoteSize(url)
            if (remote != null && remote == size) {
                synchronized(state) { state[url] = StateEntry(dest.relativeTo(outDir).invariantSeparatorsPath, size) }
                skippedCount++; skippedBytes += size
                return true
            }
            if (remote != null) progress("[REDOWNLOAD] size mismatch local=$size remote=$remote $url")
        }
        val bytes = httpGetBytes(url) ?: run {
            progress("[FAIL] $url")
            dest.delete()
            return false
        }
        dest.writeBytes(bytes)
        synchronized(state) {
            state[url] = StateEntry(dest.relativeTo(outDir).invariantSeparatorsPath, bytes.size.toLong())
        }
        downloadedCount++
        downloadedBytes += bytes.size
        progress("[OK] $url -> $dest (${bytes.size} bytes)")
        return true
    }

    private fun remoteSize(url: String): Long? {
        return try {
            val req = Request.Builder().url(url).header("User-Agent", UA).head().build()
            client.newCall(req).execute().use { resp ->
                resp.header("Content-Length")?.toLongOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    // ---- extensionless sniffing ---------------------------------------
    private val genericSegs = setOf(
        "original", "file", "img", "image", "download",
        "media", "asset", "assets", "0", "1", "v1", "thumb",
    )

    private fun sniffDownload(url: String): File? {
        sniffTried.add(url)
        val bytes = httpGetBytes(url)
        if (bytes == null) {
            progress("[SNIFF-FAIL] download failed $url")
            sniffFailed.add(mapOf("url" to url, "reason" to "download failed", "suggested" to sniffStem(url)))
            return null
        }
        val ext = sniffExt(bytes.take(2048).toByteArray()) ?: run {
            progress("[SNIFF-FAIL] unknown content type $url")
            sniffFailed.add(mapOf("url" to url, "reason" to "unknown content type (not PNG/JPEG/MP3/etc.)", "suggested" to sniffStem(url)))
            return null
        }
        var rel = "assets/${sniffStem(url)}.$ext"
        val clash = synchronized(state) { state.values.any { it.dest == rel } }
        if (clash) rel = "assets/${sniffStem(url)}-${sha1(url).substring(0, 8)}.$ext"
        val dest = File(outDir, rel)
        dest.parentFile?.mkdirs()
        if (!(dest.exists() && dest.length() == bytes.size.toLong())) dest.writeBytes(bytes)
        synchronized(state) { state[url] = StateEntry(rel, dest.length()) }
        downloadedCount++
        downloadedBytes += dest.length()
        downloaded[url] = dest.absolutePath
        sniffed[url] = rel
        progress("[SNIFF-OK] $url -> $dest (${dest.length()} bytes, .$ext)")
        return dest
    }

    private fun sniffStem(url: String): String {
        val segs = URI(url).path.split("/").filter { it.isNotEmpty() }
        var cand = ""
        if (segs.isNotEmpty()) {
            cand = segs.last()
            if (cand.lowercase() in genericSegs && segs.size >= 2) cand = segs[segs.size - 2]
        }
        cand = cand.replace(Regex("[^A-Za-z0-9_.\\-]"), "-").trim('.', '-')
        return cand.ifEmpty { sha1(url).substring(0, 12) }
    }

    /** Magic-byte sniffing (same table as the desktop extractor). */
    fun sniffExt(head: ByteArray): String? {
        fun startsWith(vararg bs: Byte): Boolean = head.size >= bs.size && bs.indices.all { head[it] == bs[it] }
        return when {
            head.size >= 8 && head.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) -> "png"
            head.size >= 3 && startsWith(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) -> "jpg"
            head.size >= 6 && (head.copyOfRange(0, 6).toString(Charsets.US_ASCII) in setOf("GIF87a", "GIF89a")) -> "gif"
            head.size >= 12 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF" && head.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WEBP" -> "webp"
            head.size >= 12 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "RIFF" && head.copyOfRange(8, 12).toString(Charsets.US_ASCII) == "WAVE" -> "wav"
            head.size >= 2 && startsWith(0x42, 0x4D) -> "bmp"
            head.size >= 3 && head.copyOfRange(0, 3).toString(Charsets.US_ASCII) == "ID3" -> "mp3"
            head.size >= 2 && startsWith(0xFF.toByte(), 0xFB.toByte()) -> "mp3"
            head.size >= 2 && startsWith(0xFF.toByte(), 0xF3.toByte()) -> "mp3"
            head.size >= 2 && startsWith(0xFF.toByte(), 0xF2.toByte()) -> "mp3"
            head.size >= 12 && head.copyOfRange(4, 8).toString(Charsets.US_ASCII) == "ftyp" ->
                if (head.copyOfRange(8, 12).toString(Charsets.US_ASCII) in setOf("M4A ", "M4B ")) "m4a" else "mp4"
            head.size >= 4 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "OggS" -> "ogg"
            head.size >= 4 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "fLaC" -> "flac"
            head.size >= 4 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "wOFF" -> "woff"
            head.size >= 4 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "wOF2" -> "woff2"
            head.size >= 4 && head.copyOfRange(0, 4).contentEquals(byteArrayOf(0, 1, 0, 0)) -> "ttf"
            head.size >= 4 && head.copyOfRange(0, 4).toString(Charsets.US_ASCII) == "OTTO" -> "otf"
            head.size >= 4 && head.copyOfRange(0, 4).contentEquals(byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte())) -> "webm"
            else -> {
                val low = head.take(512).toByteArray().toString(Charsets.UTF_8).trimStart().lowercase()
                if (low.startsWith("<svg") || (low.startsWith("<?xml") && "<svg" in low)) "svg" else null
            }
        }
    }

    // ---- HTTP helpers --------------------------------------------------
    private fun executeWithRetry(req: Request, attempts: Int = 3): String? {
        var last: Exception? = null
        repeat(attempts) { i ->
            try {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    return resp.body?.string()
                }
            } catch (e: Exception) {
                last = e
                // 4xx is permanent (dead link, expired share) — retrying
                // only burns the backoff; fail fast instead.
                if (e is IllegalStateException && e.message?.startsWith("HTTP 4") == true) {
                    progress("HTTP failed (no retry, client error): ${e.message}")
                    return null
                }
                // Exponential backoff (v1.2.0): 1s, then 2s.
                if (i < attempts - 1) Thread.sleep(1000L * (i + 1))
            }
        }
        progress("HTTP failed after $attempts attempts: ${last?.message}")
        return null
    }

    private fun httpGetBytes(url: String): ByteArray? {
        var last: Exception? = null
        repeat(3) { i ->
            try {
                val req = Request.Builder().url(url).header("User-Agent", UA).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    return resp.body?.bytes()
                }
            } catch (e: Exception) {
                last = e
                // 4xx is permanent (dead asset) — fail fast, no backoff.
                if (e is IllegalStateException && e.message?.startsWith("HTTP 4") == true) {
                    progress("GET failed (no retry, client error): $url (${e.message})")
                    return null
                }
                // Exponential backoff (v1.2.0): 1s, then 2s (2 retries).
                if (i < 2) Thread.sleep(1000L * (i + 1))
            }
        }
        progress("GET failed: $url (${last?.message})")
        return null
    }

    private fun httpGetString(url: String): String? {
        val bytes = httpGetBytes(url) ?: return null
        return bytes.toString(Charsets.UTF_8)
    }

    // ---- state / meta / coverage --------------------------------------
    private fun loadState() {
        val f = File(outDir, ".extract_state.json")
        if (!f.exists()) return
        runCatching {
            val obj = Json.parseToJsonElement(f.readText(Charsets.UTF_8)) as JsonObject
            for ((url, v) in obj) {
                val o = v as? JsonObject ?: continue
                val dest = o["dest"]?.let { (it as? JsonPrimitive)?.content } ?: continue
                val size = o["size"]?.let { (it as? JsonPrimitive)?.content?.toLongOrNull() } ?: 0L
                state[url] = StateEntry(dest, size)
                destToUrl[File(outDir, dest).absolutePath] = url
            }
        }.onFailure { progress("[STATE] ignoring corrupt .extract_state.json: ${it.message}") }
    }

    private fun saveState() {
        val obj = buildJsonObject {
            for ((url, e) in state) {
                put(url, buildJsonObject {
                    put("dest", e.dest)
                    put("size", e.size)
                })
            }
        }
        val tmp = File(outDir, ".extract_state.json.tmp")
        tmp.writeText(Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), obj), Charsets.UTF_8)
        tmp.renameTo(File(outDir, ".extract_state.json"))
    }

    private fun writeMeta(meta: ShareMeta) {
        File(outDir, "_meta.json").writeText(
            Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), meta.toJsonObject()),
            Charsets.UTF_8,
        )
    }

    private fun writeCoverage(threads: Int) {
        val obj = buildJsonObject {
            put("threads", threads)
            put("stats", buildJsonObject {
                put("downloaded", downloadedCount)
                put("downloaded_bytes", downloadedBytes)
                put("skipped", skippedCount)
                put("skipped_bytes", skippedBytes)
            })
            put("new_urls_by_pattern", buildJsonObject {
                for ((k, v) in coverage) put(k, v)
            })
            put("sniffed", buildJsonObject {
                for ((k, v) in sniffed) put(k, v)
            })
            put("sniff_failed", buildJsonObject {
                // kept as an object keyed by url for readability
                for (item in sniffFailed) put(item["url"] ?: "", item["reason"] ?: "")
            })
        }
        File(outDir, "_coverage.json").writeText(
            Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), obj),
            Charsets.UTF_8,
        )
    }

    // ---- URL helpers ---------------------------------------------------
    /** Python urllib urljoin equivalent for the cases used here. */
    fun resolve(base: String, ref: String): String {
        return try {
            URI(base).resolve(ref).toString()
        } catch (_: Exception) {
            if (ref.startsWith("http")) ref else base.substringBeforeLast("/") + "/" + ref.trimStart('/')
        }
    }

    private fun sha1(s: String): String {
        val d = MessageDigest.getInstance("SHA-1").digest(s.toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }
}
