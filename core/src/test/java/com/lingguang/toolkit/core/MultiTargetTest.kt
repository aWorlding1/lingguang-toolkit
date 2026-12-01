package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.ApkPackager
import com.lingguang.toolkit.core.apk.IntegrityCheck
import com.lingguang.toolkit.core.apk.Signing
import com.lingguang.toolkit.core.axml.AxmlDocument
import java.io.File
import java.util.zip.ZipFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Multi-target packaging (v1.2.0; v1.12.0 retargeted at the
 * source-built shell): the 美妆店 bundle packaged against every
 * embedded shell template (28/34/35/36 × portrait, plus landscape
 * for 28 and 36). Each packaged APK must:
 *  - badging: right package / version / targetSdkVersion / 4 permissions
 *  - manifest (re-parsed in-JVM): launcher activity
 *    (com.template.lingguang.PlayerActivity) + receiver
 *    (com.template.lingguang.DownloadReceiver) carry
 *    android:exported=true for targets >= 31; screenOrientation matches
 *    the choice (1 = portrait, 0 = landscape); the application carries
 *    android:enableOnBackInvokedCallback=true only for target 36
 *  - dex: the PlayerActivity class is present; the old binary
 *    template's classes (mt.webapp.setwebapp) are gone; no
 *    PendingIntent FLAG_IMMUTABLE / registerReceiver patch markers —
 *    the shell has no PendingIntent and registers no receivers at
 *    runtime (its DOWNLOAD_COMPLETE receiver is manifest-declared)
 *  - apksigner verify v1/v2/v3 true; zipalign pass
 *  - IntegrityCheck (the on-device verifier) reports ok
 */
class MultiTargetTest {

    private val buildTools = File(
        System.getenv("BUILD_TOOLS")
            ?: "/home/hatch/workspace/tools/AndroidToolchainOffline/payload/Android/Sdk/build-tools/36.0.0",
    )

    private fun resource(name: String): File {
        val url = javaClass.classLoader.getResource(name)
            ?: throw AssertionError("missing test resource: $name")
        return File(url.toURI())
    }

    /** The embedded template variants live in app/src/main/assets/. */
    private fun templateAsset(name: String): File {
        val candidates = listOf(
            System.getenv("TEMPLATE_ASSETS_DIR")?.let { File(it, name) },
            File("../app/src/main/assets", name),
            File("app/src/main/assets", name),
            File(System.getProperty("user.dir"), "../app/src/main/assets/$name"),
        ).filterNotNull()
        val found = candidates.firstOrNull { it.isFile }
            ?: throw AssertionError("template asset not found: $name (tried $candidates)")
        return found
    }

    private fun runTool(tool: String, vararg args: String): Pair<Int, String> {
        val pb = ProcessBuilder(listOf(File(buildTools, tool).absolutePath) + args)
        pb.environment()["LC_ALL"] = "C.UTF-8"
        val proc = pb.start()
        val out = proc.inputStream.readBytes().toString(Charsets.UTF_8) +
            proc.errorStream.readBytes().toString(Charsets.UTF_8)
        return proc.waitFor() to out
    }

    private fun dexBytes(apk: File): ByteArray =
        ZipFile(apk).use { zf ->
            zf.entries().toList()
                .filter { it.name.matches(Regex("classes\\d*\\.dex")) }
                .sortedBy { it.name }
                .fold(ByteArray(0)) { acc, e -> acc + zf.getInputStream(e).readBytes() }
        }

    private fun packageFor(targetSdk: Int, orientation: ApkPackager.Orientation): File {
        val bundle = resource("bundle-meizhuangdian")
        val workDir = File("build/multitarget-work").apply { mkdirs() }
        val suffix = if (orientation == ApkPackager.Orientation.LANDSCAPE) "-landscape" else ""
        val outApk = File(workDir, "meizhuangdian-target$targetSdk$suffix.apk")
        val template = templateAsset(ApkPackager.templateAssetFor(targetSdk, orientation))
        val result = ApkPackager.packageApk(
            templateApk = template,
            request = ApkPackager.Request(
                packageName = "com.flashapp.meizhuangdian",
                versionCode = 33,
                versionName = "1.0.33",
                appLabel = "美妆店模拟器",
                bundleDir = bundle,
                iconPng = null,
                targetSdk = targetSdk,
                orientation = orientation,
            ),
            signingKey = Signing.generateEphemeralKey(),
            outApk = outApk,
            workDir = File(workDir, "tmp-$targetSdk$suffix"),
        )
        println("target $targetSdk $orientation: ${outApk.length()} bytes, " +
            "webapp ${result.webappFiles} files, phases=${result.phaseMillis}")
        assertTrue("webapp must contain the bundle", result.webappFiles >= 20)

        // --- aapt2 badging ---
        val (badgingCode, badging) = runTool("aapt2", "dump", "badging", outApk.absolutePath)
        assertEquals(0, badgingCode)
        assertTrue(badging.contains("package: name='com.flashapp.meizhuangdian' versionCode='33' versionName='1.0.33'"))
        // v1.10.0 hardening: the AXML surgery sets the application
        // label from the bundle name — a reference-typed label in
        // the template would make setString throw, and a missed
        // label would ship the template's "项目模板" name. Assert
        // the packaged APK actually carries the app's label.
        assertTrue("badging must show the app label:\n$badging",
            badging.contains("application-label:'美妆店模拟器'"))
        assertTrue("badging must show targetSdk $targetSdk:\n$badging",
            badging.contains("targetSdkVersion:'$targetSdk'"))
        assertTrue(badging.contains("minSdkVersion:'21'"))
        assertEquals(4, badging.lines().count { it.startsWith("uses-permission:") })

        // --- manifest re-parse (in-JVM): exported + orientation ---
        val ns = "http://schemas.android.com/apk/res/android"
        ZipFile(outApk).use { zf ->
            val doc = AxmlDocument.parse(
                zf.getInputStream(zf.getEntry("AndroidManifest.xml")).readBytes(),
            )
            val activity = doc.elements().first {
                it.name == "activity" &&
                    it.attribute("name", ns)?.stringValue == ApkPackager.TEMPLATE_ACTIVITY
            }
            val orient = activity.attribute("screenOrientation", ns)
            assertTrue("launcher activity must carry screenOrientation", orient != null)
            assertEquals(orientation.screenOrientationValue, orient!!.data)
            if (targetSdk >= 31) {
                val exported = activity.attribute("exported", ns)
                assertTrue("launcher activity must be exported at target $targetSdk",
                    exported != null && exported.data != 0)
                val receiver = doc.elements().first {
                    it.name == "receiver" &&
                        it.attribute("name", ns)?.stringValue == "com.template.lingguang.DownloadReceiver"
                }
                val rExported = receiver.attribute("exported", ns)
                assertTrue("receiver must be exported at target $targetSdk",
                    rExported != null && rExported.data != 0)
            }
            // Predictive-back flag: only the target-36 shell sets it.
            val app = doc.firstElement("application")!!
            val backAttr = app.attribute("enableOnBackInvokedCallback", ns)
            if (targetSdk >= 36) {
                assertTrue("target 36 must enable OnBackInvokedCallback",
                    backAttr != null && backAttr.data != 0)
            } else {
                assertTrue("target $targetSdk must not enable OnBackInvokedCallback",
                    backAttr == null || backAttr.data == 0)
            }
        }

        // --- dex markers (source-built shell) ---
        val dex = dexBytes(outApk)
        val dexText = dex.toString(Charsets.ISO_8859_1)
        assertTrue("PlayerActivity must be in the dex",
            dexText.contains("com/template/lingguang/PlayerActivity"))
        assertTrue("DownloadReceiver must be in the dex",
            dexText.contains("com/template/lingguang/DownloadReceiver"))
        assertFalse("old binary template activity must be gone",
            dexText.contains("mt/webapp/setwebapp"))
        // The back-callback code ships in every shell variant (guarded
        // at runtime by SDK_INT + targetSdkVersion); only the
        // manifest flag above differs per target.
        assertTrue("OnBackInvokedCallback must be in the dex",
            dexText.contains("OnBackInvokedCallback"))

        // --- apksigner + zipalign (external confirmation) ---
        val (signCode, signOut) = runTool("apksigner", "verify", "--verbose", outApk.absolutePath)
        assertEquals(0, signCode)
        assertTrue(signOut.contains("Verified using v1 scheme (JAR signing): true"))
        assertTrue(signOut.contains("Verified using v2 scheme (APK Signature Scheme v2): true"))
        assertTrue(signOut.contains("Verified using v3 scheme (APK Signature Scheme v3): true"))
        val (zaCode, zaOut) = runTool("zipalign", "-c", "-v", "4", outApk.absolutePath)
        assertEquals(0, zaCode)
        assertTrue(zaOut.contains("Verification successful"))

        // --- on-device integrity check (in-JVM, same code the app runs) ---
        val report = IntegrityCheck.verify(outApk)
        println("integrity target $targetSdk $orientation: ${report.summaryLine()}")
        assertTrue("integrity check failed: $report", report.ok)
        assertEquals(targetSdk, report.targetSdk)
        assertEquals(21, report.minSdk)
        assertEquals(orientation.screenOrientationValue, report.screenOrientation)
        assertEquals(4, report.permissions.size)
        return outApk
    }

    @Test fun `package target 28 portrait`() { packageFor(28, ApkPackager.Orientation.PORTRAIT) }
    @Test fun `package target 34 portrait`() { packageFor(34, ApkPackager.Orientation.PORTRAIT) }
    @Test fun `package target 35 portrait`() { packageFor(35, ApkPackager.Orientation.PORTRAIT) }
    @Test fun `package target 36 portrait`() { packageFor(36, ApkPackager.Orientation.PORTRAIT) }
    @Test fun `package target 28 landscape`() { packageFor(28, ApkPackager.Orientation.LANDSCAPE) }
    @Test fun `package target 36 landscape`() { packageFor(36, ApkPackager.Orientation.LANDSCAPE) }

    @Test
    fun `template asset mapping covers all four shell variants`() {
        for (target in listOf(28, 34, 35, 36)) {
            for (orientation in ApkPackager.Orientation.values()) {
                val name = ApkPackager.templateAssetFor(target, orientation)
                assertTrue("$name must exist", templateAsset(name).isFile)
            }
        }
        // v1.12.0: one template per targetSdk — orientation no longer
        // selects an asset (the old -h variants are gone; the packager
        // sets screenOrientation at package time).
        assertEquals("template-sq.apk", ApkPackager.templateAssetFor(28, ApkPackager.Orientation.PORTRAIT))
        assertEquals("template-sq.apk", ApkPackager.templateAssetFor(28, ApkPackager.Orientation.LANDSCAPE))
        assertEquals("template-36.apk", ApkPackager.templateAssetFor(36, ApkPackager.Orientation.PORTRAIT))
        assertEquals("template-36.apk", ApkPackager.templateAssetFor(36, ApkPackager.Orientation.LANDSCAPE))
    }

    @Test
    fun `axml addAttribute round-trips on the shell template manifest`() {
        val template = templateAsset("template-sq.apk")
        val manifestBytes = ZipFile(template).use { zf ->
            zf.getInputStream(zf.getEntry("AndroidManifest.xml")).readBytes()
        }
        val doc = AxmlDocument.parse(manifestBytes)
        val ns = "http://schemas.android.com/apk/res/android"
        val activity = doc.elements().first {
            it.name == "activity" && it.attribute("name", ns)?.stringValue == ApkPackager.TEMPLATE_ACTIVITY
        }
        assertTrue(activity.attribute("screenOrientation", ns) == null)
        activity.addAttribute(ns, "screenOrientation", AxmlDocument.TYPE_INT_DEC, 0, "landscape")
        val reparsed = AxmlDocument.parse(doc.toByteArray())
        val again = reparsed.elements().first {
            it.name == "activity" && it.attribute("name", ns)?.stringValue == ApkPackager.TEMPLATE_ACTIVITY
        }
        val attr = again.attribute("screenOrientation", ns)
        assertTrue(attr != null)
        assertEquals(0, attr!!.data)
        assertEquals(AxmlDocument.TYPE_INT_DEC, attr.dataType)
        // The literal lives in the raw value (enum int attributes keep
        // the string form as rawValue, not as the typed value).
        assertEquals("landscape", reparsed.stringAt(attr.rawValue))
    }
}
