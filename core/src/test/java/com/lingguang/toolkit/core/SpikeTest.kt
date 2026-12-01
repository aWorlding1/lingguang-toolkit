package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.Signing
import com.lingguang.toolkit.core.axml.ArscPatcher
import com.lingguang.toolkit.core.axml.AxmlDocument
import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.LingguangApi
import com.lingguang.toolkit.core.extract.PackageNaming
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Feasibility spike (runs on the JVM, before any UI is written):
 *  (a) AXML package rename works and the result passes `aapt dump badging`
 *      with the new package;
 *  (b) apksig signing + zipalign produce an APK that `apksigner verify`
 *      reports v1/v2/v3 true.
 * Test input: the SQ template + the 美妆店模拟器 bundle fixture.
 */
class SpikeTest {

    // Build-tools for the external checks (aapt2/apksigner/zipalign).
    // Default: the offline toolchain's build-tools 36.0.0 (see README).
    private val buildTools = File(
        System.getenv("BUILD_TOOLS")
            ?: "/home/hatch/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/build-tools/36.0.0",
    )

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    private fun runTool(tool: String, vararg args: String): Pair<Int, String> {
        val pb = ProcessBuilder(listOf(File(buildTools, tool).absolutePath) + args)
        pb.environment()["LC_ALL"] = "C.UTF-8"
        val proc = pb.start()
        val out = proc.inputStream.readBytes().toString(Charsets.UTF_8) +
            proc.errorStream.readBytes().toString(Charsets.UTF_8)
        val code = proc.waitFor()
        return code to out
    }

    /** 512x512 launcher icon from a cover image (test-only ImageIO path;
     * the Android app uses android.graphics instead). */
    private fun makeIcon512(cover: File): ByteArray {
        val src: BufferedImage = ImageIO.read(cover)
            ?: throw AssertionError("cannot read cover $cover")
        val side = minOf(src.width, src.height)
        val cropped = src.getSubimage((src.width - side) / 2, (src.height - side) / 2, side, side)
        val out = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
        val g: Graphics2D = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(cropped, 0, 0, 512, 512, null)
        g.dispose()
        val baos = ByteArrayOutputStream()
        ImageIO.write(out, "png", baos)
        return baos.toByteArray()
    }

    @Test
    fun `axml manifest rewrite round-trips`() {
        val template = resource("template-sq.apk")
        val manifestBytes = ZipFile(template).use { zf ->
            zf.getInputStream(zf.getEntry("AndroidManifest.xml")).readBytes()
        }
        val removed = mutableListOf<String>()
        val rewritten = ApkPackager.rewriteManifest(
            manifestBytes,
            ApkPackager.Request(
                packageName = "com.flashapp.meizhuangdian",
                versionCode = 33,
                versionName = "1.0.33",
                appLabel = "美妆店模拟器",
                bundleDir = resource("bundle-meizhuangdian"),
                iconPng = null,
            ),
            removed,
        )
        // v1.12.0: the source-built shell declares exactly the 4 KEEP
        // permissions plus the one AGP auto-adds
        // (<package>.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION) — so
        // the rewrite removes 1, not the old template's 14 (18 -> 4).
        assertEquals(
            listOf("com.template.lingguang.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"),
            removed.sorted(),
        )
        val doc = AxmlDocument.parse(rewritten)
        val manifest = doc.firstElement("manifest")!!
        assertEquals("com.flashapp.meizhuangdian", manifest.attribute("package")!!.stringValue)
        val ns = "http://schemas.android.com/apk/res/android"
        assertEquals(33, manifest.attribute("versionCode", ns)!!.data)
        assertEquals("1.0.33", manifest.attribute("versionName", ns)!!.stringValue)
        val app = doc.firstElement("application")!!
        assertEquals("美妆店模拟器", app.attribute("label", ns)!!.stringValue)
        val provider = doc.elements().first { it.name == "provider" }
        assertEquals(
            "com.flashapp.meizhuangdian.fileProvider",
            provider.attribute("authorities", ns)!!.stringValue,
        )
        val perms = doc.elements().filter { it.name == "uses-permission" }
            .map { it.attribute("name", ns)!!.stringValue }.sorted()
        assertEquals(
            listOf(
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.INTERNET",
                "android.permission.MODIFY_AUDIO_SETTINGS",
                "android.permission.VIBRATE",
            ),
            perms,
        )
        println("AXML rewrite OK: package/version/label/authorities/permissions verified on re-parse")
    }

    @Test
    fun `arsc package patch removes old name`() {
        val template = resource("template-sq.apk")
        val arsc = ZipFile(template).use { zf ->
            zf.getInputStream(zf.getEntry("resources.arsc")).readBytes()
        }
        // v1.12.0: the source-built shell's arsc package IS the
        // manifest package "com.template.lingguang" (the old binary
        // template's ".atrbfac" suffix was an apktool-rebuild quirk).
        assertEquals(1, ArscPatcher.countOccurrences(arsc, ApkPackager.TEMPLATE_ARSC_PACKAGE))
        val patched = ArscPatcher.patchPackage(arsc, ApkPackager.TEMPLATE_ARSC_PACKAGE, "com.flashapp.meizhuangdian")
        assertEquals(0, ArscPatcher.countOccurrences(patched.patched, ApkPackager.TEMPLATE_ARSC_PACKAGE))
        assertEquals(1, ArscPatcher.countOccurrences(patched.patched, "com.flashapp.meizhuangdian"))
        assertEquals(arsc.size, patched.patched.size)
        println("arsc patch OK: ${patched.packages}")
    }

    @Test
    fun `extraction parsing matches recorded api fixture`() {
        val fixture = resource("queryShareInfo-wanglian.json").readText(Charsets.UTF_8)
        val meta = LingguangApi.parseShareResponse(
            fixture,
            "https://www.lingguang.com/share/CONTENT-0019040000",
            "CONTENT-0019040000",
        )
        assertEquals("网恋模拟器", meta.appName)
        assertEquals("51", meta.version)
        assertEquals(
            "https://render.lingguangcontent.com/p/lingguang/0a-6aebe8c24bb80436b584ea89/index.html",
            meta.packageUrl,
        )
        assertEquals("flashapp-0395f750f9b641f3".length, meta.artifactId?.length ?: 0)
        println("parse OK: app=${meta.appName} v=${meta.version} author=${meta.author}")
    }

    @Test
    fun `package naming derives expected segments`() {
        assertEquals("com.flashapp.meizhuangdian", PackageNaming.packageFor("美妆店模拟器", 1))
        assertEquals("com.flashapp.wanglian", PackageNaming.packageFor("网恋模拟器", 1))
        assertEquals("com.flashapp.zhiling", PackageNaming.packageFor("指令动作游戏", 2))
        assertEquals("com.flashapp.haomenqianjin", PackageNaming.packageFor("现代豪门千金模拟器", 3))
        assertEquals("com.flashapp.tuanbo", PackageNaming.packageFor("团播星途", 10))
        assertEquals(33 to "1.0.33", PackageNaming.versionFromMeta("33"))
        println("naming OK")
    }

    @Test
    fun `full package sign and verify end to end`() {
        val template = resource("template-sq.apk")
        val bundle = resource("bundle-meizhuangdian")
        val workDir = File("build/spike-work").apply { mkdirs() }
        val outApk = File(workDir, "美妆店模拟器_1.0.33.apk")
        val icon = makeIcon512(File(bundle, "image.jpg"))
        println("icon: ${icon.size} bytes PNG 512x512")

        val result = ApkPackager.packageApk(
            templateApk = template,
            request = ApkPackager.Request(
                packageName = "com.flashapp.meizhuangdian",
                versionCode = 33,
                versionName = "1.0.33",
                appLabel = "美妆店模拟器",
                bundleDir = bundle,
                iconPng = icon,
            ),
            signingKey = Signing.generateEphemeralKey(),
            outApk = outApk,
            workDir = File(workDir, "tmp"),
        )
        println("packaged: ${result.apk} ${outApk.length()} bytes, " +
            "webapp ${result.webappFiles} files / ${result.webappBytes} bytes, " +
            "permissions removed: ${result.permissionsRemoved.size}")
        assertTrue("webapp must contain the bundle", result.webappFiles >= 20)

        // apksig's own verifier (in-JVM)
        val v = Signing.verify(outApk)
        println("apksig verify: verified=${v.verified} v1=${v.v1} v2=${v.v2} v3=${v.v3} errors=${v.errors}")
        assertTrue("apksig verify failed: ${v.errors}", v.verified)
        assertTrue(v.v1); assertTrue(v.v2); assertTrue(v.v3)

        // aapt2 badging (external confirmation)
        val (badgingCode, badging) = runTool("aapt2", "dump", "badging", outApk.absolutePath)
        println("aapt2 badging (exit=$badgingCode):\n$badging")
        assertEquals(0, badgingCode)
        assertTrue(badging.contains("package: name='com.flashapp.meizhuangdian' versionCode='33' versionName='1.0.33'"))
        assertTrue(badging.contains("application-label:'美妆店模拟器'"))
        assertTrue(badging.contains("application-icon-160:'res/mipmap/icon.png'"))
        val permLines = badging.lines().filter { it.startsWith("uses-permission:") }
        assertEquals(4, permLines.size)

        // apksigner verify (external confirmation)
        val (signCode, signOut) = runTool("apksigner", "verify", "--verbose", outApk.absolutePath)
        println("apksigner verify (exit=$signCode):\n$signOut")
        assertEquals(0, signCode)
        assertTrue(signOut.contains("Verified using v1 scheme (JAR signing): true"))
        assertTrue(signOut.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
        assertTrue(signOut.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))

        // zipalign check (external confirmation; must survive signing)
        val (zaCode, zaOut) = runTool("zipalign", "-c", "-v", "4", outApk.absolutePath)
        println("zipalign -c (exit=$zaCode), tail:\n${zaOut.lines().takeLast(5).joinToString("\n")}")
        assertEquals(0, zaCode)
        assertTrue(zaOut.contains("Verification successful"))
    }
}
