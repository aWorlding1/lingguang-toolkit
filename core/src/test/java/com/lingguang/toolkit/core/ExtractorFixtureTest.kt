package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.LingguangApi
import com.lingguang.toolkit.core.extract.MetaJson
import com.lingguang.toolkit.core.extract.ZipExport
import java.io.File
import java.util.zip.ZipFile
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Offline extraction fixture test (v1.11.0 hardening): the Kotlin
 * extractor's parsing + localization + ZIP export, proved against
 * REAL Lingguang data with no network in the test.
 *
 * Fixture provenance (recorded 2026-11-30, stated honestly because
 * it matters):
 * - The live queryShareInfo for the 美妆店 share
 *   (FLASH_APP-0019047530) is DEAD upstream as of 2026-11-30:
 *   the API returns SHARE_CONTENT_INVALID ("分享内容无效") — the
 *   share was unshared/removed after the 2026-11-28 extraction.
 *   That real response is kept as
 *   queryShareInfo-meizhuangdian-invalid.json, and the test below
 *   proves the parser rejects it instead of returning garbage.
 *   The USER_PROFILE token for the author's profile was never
 *   recorded, so a live profile re-fetch is not possible either.
 * - The SUCCESS-path parse is therefore proved against the other
 *   real recorded response, queryShareInfo-wanglian.json (网恋模拟
 *   器， recorded 2026-11-28).
 * - The extraction itself runs against the already-extracted
 *   美妆店 bundle (core/src/test/resources/bundle-meizhuangdian —
 *   byte-identical to
 *   ~/workspace/lingguang-extraction/profile-xiaosuishixue-outputs/01-美妆店模拟器,
 *   the genuine 2026-11-28 extraction). Its _meta.json is the
 *   metadata the desktop extractor recorded from the then-live
 *   queryShareInfo response; its index-original.html + assets are
 *   the real upstream bytes. An OkHttp interceptor serves those
 *   bytes for every URL the extractor asks for, so the full
 *   download → scan → localize → rebuild pipeline runs offline.
 */
class ExtractorFixtureTest {

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    @Test fun `dead meizhuangdian share is rejected, not parsed`() {
        val body = resource("queryShareInfo-meizhuangdian-invalid.json")
            .readText(Charsets.UTF_8)
        try {
            LingguangApi.parseShareResponse(
                body,
                "https://www.lingguang.com/share/FLASH_APP-0019047530",
                "FLASH_APP-0019047530",
            )
            fail("expected ApiException for SHARE_CONTENT_INVALID")
        } catch (e: LingguangApi.ApiException) {
            assertTrue(e.message!!.contains("SHARE_CONTENT_INVALID"))
        }
    }

    @Test fun `recorded wanglian response parses to the full meta`() {
        val fixture = resource("queryShareInfo-wanglian.json").readText(Charsets.UTF_8)
        val meta = LingguangApi.parseShareResponse(
            fixture,
            "https://www.lingguang.com/share/CONTENT-93028d99-170b-45c3-9d09-191da371f1fd19",
            "CONTENT-93028d99-170b-45c3-9d09-191da371f1fd19",
        )
        assertEquals("网恋模拟器", meta.appName)
        assertEquals("51", meta.version)
        assertEquals("FLASH_APP-0055359323", meta.contentId)
        assertEquals("FLASH_APP", meta.contentType)
        assertEquals("我的网恋对象居然是我的高冷同桌", meta.shareTitle)
        assertEquals("巴黎", meta.author)
        assertEquals("flashapp-3a618650c0814575", meta.artifactId)
        assertEquals(
            "https://render.lingguangcontent.com/p/lingguang/0a-6aebe8c24bb80436b584ea89/index.html",
            meta.packageUrl,
        )
    }

    /**
     * An OkHttpClient that answers every request from the recorded
     * bundle on disk — no network. The packageUrl returns the
     * recorded index-original.html; any other URL is resolved by
     * filename (longest matching path suffix in the bundle);
     * anything unmapped is a 404, which the extractor treats as a
     * dead asset and skips (same as on the phone).
     */
    private fun fixtureClient(fixtureDir: File, packageUrl: String): OkHttpClient {
        val byRel = fixtureDir.walkTopDown().filter { it.isFile }
            .associateBy { it.relativeTo(fixtureDir).invariantSeparatorsPath }
        fun resolve(url: String): File? {
            if (url == packageUrl) return File(fixtureDir, "index-original.html")
            val path = url.substringBefore('?').substringBefore('#')
            val segs = path.substringAfter("://").substringAfter("/")
                .split("/").filter { it.isNotEmpty() }
            for (n in segs.size downTo 1) {
                byRel[segs.takeLast(n).joinToString("/")]?.let { return it }
            }
            return null
        }
        return OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val file = resolve(req.url.toString())
            if (req.method == "HEAD") {
                val b = Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(if (file != null) 200 else 404)
                    .message(if (file != null) "OK" else "Not Found")
                if (file != null) b.header("Content-Length", file.length().toString())
                b.body(ByteArray(0).toResponseBody(null)).build()
            } else if (file != null) {
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(file.readBytes().toResponseBody("application/octet-stream".toMediaType()))
                    .build()
            } else {
                Response.Builder().request(req).protocol(Protocol.HTTP_1_1)
                    .code(404).message("Not Found")
                    .body(ByteArray(0).toResponseBody(null)).build()
            }
        }.build()
    }

    @Test fun `offline extract of the real meizhuangdian bundle reproduces the recorded bundle`() {
        val fixtureDir = resource("bundle-meizhuangdian")
        val meta = MetaJson.read(fixtureDir)
            ?: throw AssertionError("fixture _meta.json unreadable")
        assertEquals("美妆店模拟器", meta.appName)
        assertEquals("33", meta.version)
        assertEquals("FLASH_APP-0019047530", meta.shareId)
        assertEquals(
            "https://render.lingguangcontent.com/p/lingguang/0a-6afdd99dd9472cc980715e28/index.html",
            meta.packageUrl,
        )

        val outDir = File("build/extractor-fixture-work").apply { deleteRecursively(); mkdirs() }
        val extractor = Extractor(client = fixtureClient(fixtureDir, meta.packageUrl!!), progress = {})
        val result = extractor.extract(meta, outDir, threads = 2)
        assertTrue("extraction should produce files, got ${result.fileCount}", result.fileCount >= 20)
        assertTrue("expected downloads, got ${result.downloaded}", result.downloaded > 0)

        // The rebuilt index is fully local: relative base href, local
        // script/style refs, no remote render host left in it.
        val index = File(outDir, "index.html").readText(Charsets.UTF_8)
        assertTrue(index.contains("<base href=\"./\">"))
        assertTrue(index.contains("./assets/index-zZSfa9OP.js"))
        assertTrue(index.contains("./assets/index-Dh16GA6i.css"))
        assertFalse("rebuilt index must not reference the remote render host",
            index.contains("render.lingguangcontent.com") ||
                index.contains("render.lingguangobjects.com"))
        // The original is kept verbatim; meta + report are written.
        assertTrue(File(outDir, "index-original.html").isFile)
        val outMeta = MetaJson.read(outDir)
        assertEquals("美妆店模拟器", outMeta?.appName)
        assertEquals("33", outMeta?.version)
        assertEquals("standard", outMeta?.structure)
        assertTrue(File(outDir, "提取报告.md").isFile)

        // The key assets landed (served from the recorded bundle).
        for (rel in listOf(
            "base.js",
            "assets/index-zZSfa9OP.js",
            "assets/index-Dh16GA6i.css",
            "material-icons.css",
            "image.jpg",
            "cloud.png",
            "loader.js",
            "yequ.hexin.mp3",
            "start.sh",
            "start.bat",
        )) {
            assertTrue("missing $rel", File(outDir, rel).isFile)
        }
    }

    @Test fun `zip export of the offline-extracted bundle is a valid relative-path zip`() {
        val fixtureDir = resource("bundle-meizhuangdian")
        val meta = MetaJson.read(fixtureDir)
            ?: throw AssertionError("fixture _meta.json unreadable")
        val outDir = File("build/extractor-fixture-zip-work").apply { deleteRecursively(); mkdirs() }
        val extractor = Extractor(client = fixtureClient(fixtureDir, meta.packageUrl!!), progress = {})
        extractor.extract(meta, outDir, threads = 2)

        val zip = File("build/extractor-fixture.zip").apply { parentFile?.mkdirs() }
        ZipExport.exportBundle(outDir, zip)
        assertTrue("zip should exist and be non-empty", zip.isFile && zip.length() > 0)
        ZipFile(zip).use { zf ->
            val names = zf.entries().toList().map { it.name }
            assertTrue(names.contains("index.html"))
            assertTrue(names.contains("_meta.json"))
            assertTrue(names.contains("base.js"))
            assertTrue(names.contains("assets/index-zZSfa9OP.js"))
            assertTrue("no absolute entries", names.none { it.startsWith("/") })
            assertTrue("no parent traversal", names.none { ".." in it })
            assertTrue("no Windows separators", names.none { '\\' in it })
        }
    }
}
