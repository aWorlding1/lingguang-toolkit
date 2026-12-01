package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.WebappBridgeScan
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `webapp.*` bridge-reference guard (v1.13.0): the source-built
 * shell deliberately omits the old shell's `webapp` JS bridge, so a
 * bundle that calls it must be caught before it ships.
 */
class WebappBridgeScanTest {

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    private fun tempBundle(vararg files: Pair<String, String>): File {
        val dir = Files.createTempDirectory("webapp-scan").toFile()
        for ((rel, content) in files) {
            val f = File(dir, rel)
            f.parentFile.mkdirs()
            f.writeText(content, Charsets.UTF_8)
        }
        return dir
    }

    @Test fun `recorded meizhuangdian fixture has zero webapp references`() {
        val r = WebappBridgeScan.scan(resource("bundle-meizhuangdian"))
        assertEquals(0, r.total)
        assertFalse(r.hasRefs)
        assertTrue(r.methods.isEmpty())
        assertTrue(r.sites.isEmpty())
        assertNull(r.warningLine())
    }

    @Test fun `synthetic bundle with webapp calls is caught with sites`() {
        // Files are scanned in sorted relative-path order (app.js
        // before index.html); raw strings start on the same line as
        // the opening quotes so the line numbers are exact.
        val dir = tempBundle(
            "index.html" to """<html><body>
<script src="app.js"></script>
<script>webapp.notify("hi");</script>
</body></html>""",
            "app.js" to """const a = webapp.fetch("/api/x");
webapp.vibrate(100);
webapp.fetch("/api/y");""",
        )
        val r = WebappBridgeScan.scan(dir)
        assertEquals(4, r.total)
        assertTrue(r.hasRefs)
        assertEquals(listOf("fetch", "vibrate", "notify"), r.methods)
        assertEquals(4, r.sites.size)
        assertEquals("app.js", r.sites[0].file)
        assertEquals(1, r.sites[0].line)
        assertEquals("fetch", r.sites[0].method)
        assertEquals("app.js", r.sites[1].file)
        assertEquals(2, r.sites[1].line)
        assertEquals("vibrate", r.sites[1].method)
        assertEquals("index.html", r.sites[3].file)
        assertEquals(3, r.sites[3].line)
        assertEquals("notify", r.sites[3].method)
        val warning = r.warningLine()!!
        assertTrue(warning.contains("4 处"))
        assertTrue(warning.contains("notify"))
        assertTrue(warning.contains("app.js:1"))
    }

    @Test fun `property chains and url paths do not count`() {
        val dir = tempBundle(
            "app.js" to """
                const x = foo.webapp.bar();
                const u = "https://cdn.example.com/webapp.lib.js";
                const y = obj.webapp;
            """.trimIndent(),
        )
        val r = WebappBridgeScan.scan(dir)
        assertEquals(0, r.total)
        assertFalse(r.hasRefs)
    }

    @Test fun `css json and binary files are not scanned`() {
        val dir = tempBundle(
            "style.css" to ".a { content: \"webapp.fetch()\"; }",
            "data.json" to """{"call": "webapp.notify()"}""",
            "index.html" to "<html></html>",
        )
        val r = WebappBridgeScan.scan(dir)
        assertEquals(0, r.total)
    }

    @Test fun `only the first five sites are kept but the total counts all`() {
        val calls = (1..8).joinToString("\n") { "webapp.call$it();" }
        val dir = tempBundle("app.js" to calls)
        val r = WebappBridgeScan.scan(dir)
        assertEquals(8, r.total)
        assertEquals(5, r.sites.size)
        assertEquals(8, r.methods.size)
        assertEquals("call1", r.sites[0].method)
        assertEquals("call5", r.sites[4].method)
    }

    @Test fun `missing dir scans clean`() {
        val r = WebappBridgeScan.scan(File(Files.createTempDirectory("webapp-scan").toFile(), "nope"))
        assertEquals(0, r.total)
        assertFalse(r.hasRefs)
    }
}
