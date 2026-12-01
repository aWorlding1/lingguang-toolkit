package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.IntegrityCheck
import com.lingguang.toolkit.core.apk.Signing
import com.lingguang.toolkit.core.axml.ArscPatcher
import com.lingguang.toolkit.core.axml.AxmlDocument
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Source-built shell packaging (v1.12.0): the 美妆店 fixture bundle
 * packaged against the shell-built templates in app/src/main/assets/
 * (one per targetSdk), asserting the manifest/zip invariants the
 * shell contract promises (docs/shell-spec.md):
 *  - manifest: package / label / targetSdk / minSdk 21 / exactly the
 *    4 KEEP permissions / PlayerActivity with screenOrientation /
 *    DownloadReceiver exported (target >= 31) / FileProvider
 *    authority renamed to <newpkg>.fileProvider
 *  - arsc: package chunk renamed to the new package (the shell's
 *    arsc package is com.template.lingguang — no .atrbfac quirk)
 *  - zip: launcher icon present (res/mipmap/icon.png, STORED),
 *    shell placeholder icon still present, webapp set == the bundle
 *    exactly (nested assets/ included), media STORED, no bookkeeping
 *    file shipped
 *  - dex: PlayerActivity present, old binary-template classes gone
 *  - external: apksigner v1/v2/v3 true, zipalign pass, and the
 *    on-device IntegrityCheck agrees
 *
 * MultiTargetTest covers the same packaging per variant with aapt2
 * badging; this test covers the shell-specific zip/manifest
 * invariants in one place.
 */
class ShellPackageTest {

    private val buildTools = File(
        System.getenv("BUILD_TOOLS")
            ?: "/home/hatch/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/build-tools/36.0.0",
    )

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    private fun templateAsset(name: String): File {
        val candidates = listOf(
            System.getenv("TEMPLATE_ASSETS_DIR")?.let { File(it, name) },
            File("../app/src/main/assets", name),
            File("app/src/main/assets", name),
            File(System.getProperty("user.dir"), "../app/src/main/assets/$name"),
        ).filterNotNull()
        return candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("template asset not found: $name (tried $candidates)")
    }

    private fun runTool(tool: String, vararg args: String): Pair<Int, String> {
        val pb = ProcessBuilder(listOf(File(buildTools, tool).absolutePath) + args)
        pb.environment()["LC_ALL"] = "C.UTF-8"
        val proc = pb.start()
        val out = proc.inputStream.readBytes().toString(Charsets.UTF_8) +
            proc.errorStream.readBytes().toString(Charsets.UTF_8)
        return proc.waitFor() to out
    }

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

    private fun packageWithShell(targetSdk: Int, orientation: ApkPackager.Orientation): File {
        val bundle = resource("bundle-meizhuangdian")
        val workDir = File("build/shellpackage-work").apply { mkdirs() }
        val suffix = if (orientation == ApkPackager.Orientation.LANDSCAPE) "-landscape" else ""
        val outApk = File(workDir, "shell-meizhuangdian-target$targetSdk$suffix.apk")
        val template = templateAsset(ApkPackager.templateAssetFor(targetSdk, orientation))
        val icon = makeIcon512(File(bundle, "image.jpg"))
        val result = ApkPackager.packageApk(
            templateApk = template,
            request = ApkPackager.Request(
                packageName = "com.flashapp.meizhuangdian",
                versionCode = 33,
                versionName = "1.0.33",
                appLabel = "美妆店模拟器",
                bundleDir = bundle,
                iconPng = icon,
                targetSdk = targetSdk,
                orientation = orientation,
            ),
            signingKey = Signing.generateEphemeralKey(),
            outApk = outApk,
            workDir = File(workDir, "tmp-$targetSdk$suffix"),
        )
        println("shell target $targetSdk $orientation: ${outApk.length()} bytes, " +
            "webapp ${result.webappFiles} files, removed=${result.permissionsRemoved}")
        assertTrue("webapp must contain the bundle", result.webappFiles >= 20)
        // v1.13.0: the recorded fixture has zero `webapp.*` bridge
        // calls, so the packager must report a clean scan.
        assertEquals(0, result.webappScan.total)
        assertFalse(result.webappScan.hasRefs)
        assertEquals(null, result.webappScan.warningLine())
        // The shell declares exactly the 4 KEEP permissions plus the
        // one AGP auto-adds; only the AGP one is stripped.
        assertEquals(
            listOf("com.template.lingguang.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"),
            result.permissionsRemoved.sorted(),
        )

        // --- manifest (re-parsed in-JVM) ---
        val ns = "http://schemas.android.com/apk/res/android"
        ZipFile(outApk).use { zf ->
            val doc = AxmlDocument.parse(
                zf.getInputStream(zf.getEntry("AndroidManifest.xml")).readBytes(),
            )
            val manifest = doc.firstElement("manifest")!!
            assertEquals("com.flashapp.meizhuangdian", manifest.attribute("package")!!.stringValue)
            assertEquals(33, manifest.attribute("versionCode", ns)!!.data)
            assertEquals("1.0.33", manifest.attribute("versionName", ns)!!.stringValue)
            val app = doc.firstElement("application")!!
            assertEquals("美妆店模拟器", app.attribute("label", ns)!!.stringValue)
            val perms = doc.elements().filter { it.name == "uses-permission" }
                .map { it.attribute("name", ns)!!.stringValue }.sorted()
            assertEquals(ApkPackager.KEEP_PERMISSIONS.sorted(), perms)
            val activity = doc.elements().first {
                it.name == "activity" &&
                    it.attribute("name", ns)?.stringValue == ApkPackager.TEMPLATE_ACTIVITY
            }
            assertEquals(orientation.screenOrientationValue,
                activity.attribute("screenOrientation", ns)!!.data)
            val provider = doc.elements().first { it.name == "provider" }
            assertEquals("com.flashapp.meizhuangdian.fileProvider",
                provider.attribute("authorities", ns)!!.stringValue)
            if (targetSdk >= 31) {
                val receiver = doc.elements().first {
                    it.name == "receiver" &&
                        it.attribute("name", ns)?.stringValue == "com.template.lingguang.DownloadReceiver"
                }
                assertTrue(receiver.attribute("exported", ns)!!.data != 0)
            }
            // --- arsc: package chunk renamed to the new package ---
            val arsc = zf.getInputStream(zf.getEntry("resources.arsc")).readBytes()
            assertEquals(0, ArscPatcher.countOccurrences(arsc, ApkPackager.TEMPLATE_ARSC_PACKAGE))
            assertEquals(1, ArscPatcher.countOccurrences(arsc, "com.flashapp.meizhuangdian"))
            assertEquals(0, ArscPatcher.countOccurrences(arsc, "com.template.lingguang.atrbfac"))

            // --- zip invariants: icon, webapp set, STORED media ---
            val entries = zf.entries().toList()
            val iconEntry = entries.firstOrNull { it.name == ApkPackager.ICON_PATH }
                ?: throw AssertionError("no launcher icon at ${ApkPackager.ICON_PATH}")
            assertEquals("icon must be STORED", ZipEntry.STORED, iconEntry.method)
            // The icon entry must carry the cover bytes (the shell's
            // placeholder at the same path is replaced, not shadowed:
            // a density-qualified placeholder would win resource
            // resolution and the cover would never show).
            val iconBytes = zf.getInputStream(iconEntry).readBytes()
            assertTrue("icon entry must be the cover PNG",
                iconBytes.contentEquals(icon))
            val expected = ApkPackager.collectBundleFiles(bundle)
                .map { "assets/webapp/${it.first}" }.toSet()
            val webapp = entries.filter { it.name.startsWith("assets/webapp/") }
            assertEquals(expected, webapp.map { it.name }.toSet())
            val storedExts = ApkPackager.STORED_EXTS.map { it.removePrefix(".") }.toSet()
            val mediaNotStored = webapp.filter {
                it.name.substringAfterLast('.', "").lowercase() in storedExts &&
                    it.method != ZipEntry.STORED
            }
            assertTrue("media must be STORED: $mediaNotStored", mediaNotStored.isEmpty())
            assertTrue("no bookkeeping file may ship",
                webapp.none { it.name.substringAfterLast('/') in ApkPackager.EXCLUDE_TOP_LEVEL })
            assertTrue("no .orig file may ship",
                webapp.none { it.name.endsWith(".orig") })
        }

        // --- dex: shell classes in, old template classes out ---
        val dex = ZipFile(outApk).use { zf ->
            zf.entries().toList()
                .filter { it.name.startsWith("classes") && it.name.endsWith(".dex") }
                .flatMap { zf.getInputStream(it).readBytes().toList() }
                .toByteArray()
        }
        val dexText = dex.toString(Charsets.ISO_8859_1)
        assertTrue(dexText.contains("com/template/lingguang/PlayerActivity"))
        assertFalse(dexText.contains("mt/webapp/setwebapp"))
        assertFalse(dexText.contains("mt/webapp/document"))
        // v1.13.0 audit: the old template's WebChromeClient /
        // WebViewClient surface ships in the source-built shell —
        // multi-window (window.open), the file chooser, and the
        // SSL-error proceed — while the `webapp` JS bridge itself is
        // gone: no addJavascriptInterface call anywhere in the shell.
        assertTrue(dexText.contains("onCreateWindow"))
        assertTrue(dexText.contains("onCloseWindow"))
        assertTrue(dexText.contains("onShowFileChooser"))
        assertTrue(dexText.contains("onReceivedSslError"))
        assertFalse(dexText.contains("addJavascriptInterface"))

        // --- external: apksigner v1/v2/v3 + zipalign + IntegrityCheck ---
        val (signCode, signOut) = runTool("apksigner", "verify", "--verbose", outApk.absolutePath)
        assertEquals(0, signCode)
        assertTrue(signOut.contains("Verified using v1 scheme (JAR signing): true"))
        assertTrue(signOut.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
        assertTrue(signOut.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
        val (zaCode, zaOut) = runTool("zipalign", "-c", "-v", "4", outApk.absolutePath)
        assertEquals(0, zaCode)
        assertTrue(zaOut.contains("Verification successful"))
        val report = IntegrityCheck.verify(outApk)
        assertTrue("integrity check failed: $report", report.ok)
        assertEquals(targetSdk, report.targetSdk)
        assertEquals(21, report.minSdk)
        assertEquals(orientation.screenOrientationValue, report.screenOrientation)
        return outApk
    }

    @Test fun `shell packages fixture for target 28 portrait`() {
        packageWithShell(28, ApkPackager.Orientation.PORTRAIT)
    }

    @Test fun `shell packages fixture for target 34 portrait`() {
        packageWithShell(34, ApkPackager.Orientation.PORTRAIT)
    }

    @Test fun `shell packages fixture for target 35 portrait`() {
        packageWithShell(35, ApkPackager.Orientation.PORTRAIT)
    }

    @Test fun `shell packages fixture for target 36 portrait`() {
        packageWithShell(36, ApkPackager.Orientation.PORTRAIT)
    }

    @Test fun `packager warns on a bundle calling the webapp bridge`() {
        val bundle = File("build/shellpackage-webapp-bundle").apply {
            deleteRecursively(); mkdirs()
        }
        File(bundle, "index.html").writeText(
            """<html><body><script>webapp.notify("hi");</script></body></html>""",
            Charsets.UTF_8,
        )
        File(bundle, "app.js").writeText("webapp.fetch(\"/api\");\n", Charsets.UTF_8)
        val workDir = File("build/shellpackage-webapp-work").apply { mkdirs() }
        val outApk = File(workDir, "shell-webapp.apk")
        val result = ApkPackager.packageApk(
            templateApk = templateAsset("template-sq.apk"),
            request = ApkPackager.Request(
                packageName = "com.flashapp.webapptest",
                versionCode = 1,
                versionName = "1.0.1",
                appLabel = "桥接测试",
                bundleDir = bundle,
                iconPng = null,
                targetSdk = 28,
                orientation = ApkPackager.Orientation.PORTRAIT,
            ),
            signingKey = Signing.generateEphemeralKey(),
            outApk = outApk,
            workDir = File(workDir, "tmp"),
        )
        assertTrue(outApk.isFile)
        assertEquals(2, result.webappScan.total)
        assertTrue(result.webappScan.hasRefs)
        // Files scan in sorted order (app.js before index.html).
        assertEquals(listOf("fetch", "notify"), result.webappScan.methods)
        val warning = result.webappScan.warningLine()!!
        assertTrue(warning.contains("2 处"))
        assertTrue(warning.contains("app.js:1"))
        assertTrue(warning.contains("index.html:1"))
    }

    @Test fun `shell packages fixture for target 28 landscape`() {
        packageWithShell(28, ApkPackager.Orientation.LANDSCAPE)
    }

    @Test fun `shell packages fixture for target 36 landscape`() {
        packageWithShell(36, ApkPackager.Orientation.LANDSCAPE)
    }
}
