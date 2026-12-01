package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.ShareMeta
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Speed (v1.2.0): the extractor downloads assets concurrently from a
 * thread pool (default 8). This test serves a synthetic bundle over a
 * local HTTP server with a fixed per-request delay and extracts it
 * twice — threads=1 (sequential) vs threads=8 (parallel) — and asserts
 * parallel is actually faster while producing the same files. The
 * delay makes the test robust on a loaded VM: sequential pays the delay
 * once per asset, parallel pays it ~once per batch of 8.
 *
 * A synthetic bundle (not the 美妆店 fixture) is used on purpose: the
 * fixture's original index points its <base href> at the real
 * render.lingguangobjects.com host, so its assets cannot be served
 * locally. The synthetic bundle has the same shape the extractor
 * relies on (base.js + assets/index-*.js/css + round-1 discoveries
 * from inside the main JS).
 */
class TimingTest {

    private val pngBytes = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
    )

    private fun buildSyntheticBundle(dir: File, base: String) {
        dir.deleteRecursively()
        File(dir, "assets").mkdirs()
        File(dir, "img").mkdirs()
        val imgs = (1..20).map { "img/%02d.png".format(it) }
        val extras = (1..8).map { "img/extra$it.png" }
        File(dir, "index.html").writeText(
            """<!DOCTYPE html><html><head><base href="$base/">
<link rel="stylesheet" href="assets/index-abc.css">
<script src="base.js"></script>
</head><body>
<script src="assets/index-abc.js"></script>
${imgs.joinToString("\n") { """<img src="$it">""" }}
</body></html>""",
        )
        File(dir, "base.js").writeText("window.base = true;\n")
        File(dir, "assets/index-abc.js").writeText(
            // NOTE: relative to assets/index-abc.js, so the extras need
            // ../ to reach the server root (a real bundle's JS references
            // its assets the same way; a bare "img/…" here 404s and the
            // retry storm dominates the timing).
            "const imgs = [\n" +
                extras.joinToString(",\n") { "\"../$it\"" } +
                "\n];\nconsole.log(imgs);\n",
        )
        File(dir, "assets/index-abc.css").writeText(
            ".a { background: url(../img/bg1.png); }\n.b { background: url(../img/bg2.png); }\n",
        )
        (imgs + extras + listOf("img/bg1.png", "img/bg2.png")).forEach { rel ->
            File(dir, rel).writeBytes(pngBytes)
        }
    }

    @Test
    fun `parallel download beats sequential on the fixture bundle`() {
        val delayMs = 100L
        val fixture = File("build/timing-fixture")
        val requestCount = java.util.concurrent.atomic.AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            requestCount.incrementAndGet()
            Thread.sleep(delayMs)
            val path = ex.requestURI.path.trimStart('/')
            val file = File(fixture, path.ifEmpty { "index.html" })
            if (!file.isFile) {
                val body = "404".toByteArray()
                ex.responseHeaders.set("Connection", "close")
                ex.sendResponseHeaders(404, body.size.toLong())
                ex.responseBody.write(body)
            } else {
                val bytes = file.readBytes()
                ex.responseHeaders.set("Content-Type", "application/octet-stream")
                // Close each connection: the JDK test server closes idle
                // keep-alive connections fast, and OkHttp then burns one
                // retry (1s backoff) per file on a stale pooled
                // connection. Real servers do not do this; without the
                // header the "sequential" number is retry time, not
                // download time.
                ex.responseHeaders.set("Connection", "close")
                ex.sendResponseHeaders(200, bytes.size.toLong())
                ex.responseBody.write(bytes)
            }
            ex.responseBody.close()
        }
        server.executor = java.util.concurrent.Executors.newCachedThreadPool()
        server.start()
        try {
            val port = server.address.port
            val base = "http://127.0.0.1:$port"
            buildSyntheticBundle(fixture, base)
            val meta = ShareMeta(
                shareUrl = "$base/index.html",
                shareId = "CONTENT-test",
                shareTitle = "计时测试应用",
                contentId = "CONTENT-test",
                contentType = "FLASH_APP",
                appName = "计时测试应用",
                packageUrl = "$base/index.html",
                version = "1",
                artifactId = "flashapp-test",
                prompt = null, summary = null, appDesc = null,
                mainScript = null, author = null, instanceId = null,
            )
            fun runOnce(threads: Int, tag: String): Pair<Long, Int> {
                val out = File("build/timing-$tag").apply { deleteRecursively(); mkdirs() }
                val failures = ArrayList<String>()
                val extractor = Extractor(progress = { msg ->
                    if ("FAIL" in msg || "failed" in msg || "REDOWNLOAD" in msg) failures.add(msg)
                })
                val t0 = System.nanoTime()
                val result = extractor.extract(meta, out, threads = threads)
                val ms = (System.nanoTime() - t0) / 1_000_000
                println("timing $tag threads=$threads: ${ms}ms, " +
                    "${result.fileCount} files, downloaded=${result.downloaded}, " +
                    "phases=${result.phaseMillis}, failures=${failures.size}")
                failures.take(5).forEach { println("  failure: $it") }
                return ms to result.fileCount
            }
            val (seqMs, seqFiles) = runOnce(1, "seq")
            val (parMs, parFiles) = runOnce(8, "par")
            println("timing: total HTTP requests served=${requestCount.get()}")
            assertEquals("parallel must extract the same files", seqFiles, parFiles)
            assertTrue("parallel must produce files (got $parFiles)", parFiles >= 30)
            println("timing: sequential=${seqMs}ms parallel=${parMs}ms " +
                "speedup=${"%.2f".format(seqMs.toDouble() / parMs)}x")
            assertTrue(
                "parallel ($parMs ms) must beat sequential ($seqMs ms)",
                parMs < seqMs,
            )
            assertTrue(File("build/timing-par", "index.html").isFile)
        } finally {
            server.stop(0)
        }
    }
}
