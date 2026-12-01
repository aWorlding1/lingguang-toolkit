package com.lingguang.toolkit.core.apk

import com.lingguang.toolkit.core.axml.ArscPatcher
import com.lingguang.toolkit.core.axml.AxmlDocument
import com.lingguang.toolkit.core.extract.WebappBridgeScan
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry

/**
 * On-device APK packaging: zip-level surgery on the embedded
 * source-built shell template — no apktool, no aapt, no shelling out
 * (none of those exist on a phone). The template is the shell module
 * (shell/, built with -PshellTargetSdk=28|34|35|36 and copied to
 * app/src/main/assets/ by ./build.sh build-shell-templates); see
 * docs/shell-spec.md for the contract it satisfies.
 *
 * Steps (mirroring the desktop build_apk.py steps that are feasible
 * on-device):
 *
 *  1. copy the template, dropping the old META-INF signatures
 *  2. replace assets/webapp/ with the staged bundle (bookkeeping files
 *     excluded, same EXCLUDE list as the desktop flow)
 *  3. rename the package in AndroidManifest.xml (AXML string-pool edit),
 *     set versionCode/versionName + app label, rename the FileProvider
 *     authorities, strip permissions down to the 4 the WebView game needs
 *  4. rename the package in resources.arsc (package-chunk header field)
 *  5. replace the launcher icon (the template ships a placeholder at
 *     res/mipmap/icon.png; the packager replaces it with the bundle
 *     cover at the same path, so the arsc keeps resolving to it)
 *  6. write the APK zipaligned (4-byte), then sign v1+v2+v3 with apksig
 *
 * Deliberately NOT done here (desktop-only, needs apktool/aapt or dex
 * editing): bundle optimisation (WebP/pngquant/MP3 re-encode).
 * TargetSdk switching is NOT done here either — the four template
 * variants are pre-built from source (shell/) and the packager just
 * picks the one matching the user's targetSdk; the orientation is set
 * here, at package time, as android:screenOrientation on the launcher
 * activity (the templates ship without it). POST_NOTIFICATIONS (33+)
 * and scoped storage are still NOT fixed — see README.md.
 */
object ApkPackager {
    /** Bookkeeping files that must never ship in the APK (same as desktop). */
    val EXCLUDE_TOP_LEVEL = setOf(
        "_api.json", "_meta.json", "index-original.html", "提取报告.md",
        "start.sh", "start.bat", "render-test.png", "offline-test.png",
        ".extract_state.json", "_coverage.json",
    )

    /** Media stored uncompressed so the WebView can mmap it (same as desktop). */
    val STORED_EXTS = setOf(".png", ".jpg", ".jpeg", ".mp3", ".mp4", ".woff", ".woff2", ".webp")

    /** The 4 permissions a WebView game needs (desktop KEEP_PERMISSIONS). */
    val KEEP_PERMISSIONS = setOf(
        "android.permission.INTERNET",
        "android.permission.ACCESS_NETWORK_STATE",
        "android.permission.MODIFY_AUDIO_SETTINGS",
        "android.permission.VIBRATE",
    )

    const val TEMPLATE_PACKAGE = "com.template.lingguang"
    // v1.12.0: the source-built shell's arsc package IS the manifest
    // package (no ".atrbfac" suffix — that was an apktool-rebuild
    // quirk of the old binary template; aapt2 badging on the shell
    // APK confirms "com.template.lingguang").
    const val TEMPLATE_ARSC_PACKAGE = "com.template.lingguang"
    const val TEMPLATE_PROVIDER_AUTHORITY = "com.template.lingguang.fileProvider"
    /** Launcher activity of the source-built shell (v1.12.0). */
    const val TEMPLATE_ACTIVITY = "com.template.lingguang.PlayerActivity"
    const val ICON_PATH = "res/mipmap/icon.png"

    /** Supported packaged-APK targetSdk values (default 28, max compatibility). */
    val TARGET_SDKS = listOf(28, 34, 35, 36)

    /** Screen orientation of the packaged game. */
    enum class Orientation(
        /** android:screenOrientation enum value (0 = landscape, 1 = portrait). */
        val screenOrientationValue: Int,
        val label: String,
    ) {
        PORTRAIT(1, "portrait"),
        LANDSCAPE(0, "landscape"),
    }

    /**
     * Embedded template asset for a (targetSdk, orientation) choice.
     * v1.12.0: the templates are the source-built shell APKs
     * (shell/, one module built with -PshellTargetSdk=28|34|35|36;
     * ./build.sh build-shell-templates copies them here). There is
     * ONE template per targetSdk: the old -h (landscape) variants are
     * gone — the H template differed from SQ only in the whole/level
     * meta-data (whole=true fullscreen vs level=true landscape), and
     * the new shell always enters fullscreen while the packager sets
     * screenOrientation at package time (see docs/shell-spec.md).
     * [orientation] is kept in the signature so the call sites
     * (MainActivity, BatchService, SelfCheckActivity) are unchanged;
     * it selects only the screenOrientation value, not the asset.
     */
    fun templateAssetFor(targetSdk: Int, orientation: Orientation): String {
        require(targetSdk in TARGET_SDKS) { "unsupported targetSdk: $targetSdk" }
        return if (targetSdk == 28) "template-sq.apk" else "template-$targetSdk.apk"
    }

    data class Request(
        /** e.g. com.flashapp.meizhuangdian */
        val packageName: String,
        val versionCode: Int,
        /** e.g. 1.0.33 */
        val versionName: String,
        val appLabel: String,
        /** Extracted + localised bundle dir (index.html at its root). */
        val bundleDir: File,
        /** 512x512 launcher icon PNG bytes, or null to keep the template (no icon). */
        val iconPng: ByteArray?,
        /** Packaged APK targetSdk (28 default). The template variant with
         * the matching smali patches must be passed as [templateApk]. */
        val targetSdk: Int = 28,
        /** Portrait (SQ template) or landscape (H template). */
        val orientation: Orientation = Orientation.PORTRAIT,
    )

    data class Result(
        val apk: File,
        val permissionsRemoved: List<String>,
        val webappFiles: Int,
        val webappBytes: Long,
        /** Per-phase timings in ms: surgery, write, sign, total. */
        val phaseMillis: Map<String, Long> = emptyMap(),
        /**
         * v1.13.0: `webapp.*` bridge references in the bundle (the
         * old shell's JS bridge, which the source-built shell does
         * NOT replicate). Callers must surface
         * [WebappBridgeScan.Result.warningLine] — never silently ship
         * a game whose bridge calls would throw at runtime.
         */
        val webappScan: WebappBridgeScan.Result =
            WebappBridgeScan.Result(0, emptyList(), emptyList()),
    )

    fun packageApk(
        templateApk: File,
        request: Request,
        signingKey: Signing.SigningKey,
        outApk: File,
        workDir: File,
    ): Result {
        require(request.packageName.matches(Regex("[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+"))) {
            "invalid package name: ${request.packageName}"
        }
        workDir.mkdirs()
        val tTotal = System.nanoTime()
        val phases = LinkedHashMap<String, Long>()
        // v1.13.0: scan for `webapp.*` bridge calls BEFORE staging —
        // the source-built shell has no such bridge, so a bundle that
        // calls it would ship a broken game. The result rides on the
        // return value; callers must surface the warning.
        val webappScan = WebappBridgeScan.scan(request.bundleDir)
        val unsigned = File(workDir, "unsigned.apk")
        val removed = mutableListOf<String>()
        var webappFiles = 0
        var webappBytes = 0L
        val tSurgery = System.nanoTime()

        // --- 1. read the template, transform entries in memory ---
        val templateEntries = readZipEntries(templateApk)
        val staged = ArrayList<Triple<String, ByteArray, Int>>() // name, bytes, method
        for (e in templateEntries) {
            when {
                e.name.startsWith("META-INF/") -> Unit // drop old signatures
                e.name.startsWith("assets/webapp/") -> Unit // replaced by the bundle
                e.name == "AndroidManifest.xml" -> {
                    staged.add(Triple(e.name, rewriteManifest(e.bytes, request, removed), ZipEntry.DEFLATED))
                }
                e.name == "resources.arsc" -> {
                    val patched = ArscPatcher.patchPackage(e.bytes, TEMPLATE_ARSC_PACKAGE, request.packageName)
                    check(patched.packages.any { it.second == TEMPLATE_ARSC_PACKAGE }) {
                        "resources.arsc has no package chunk named $TEMPLATE_ARSC_PACKAGE"
                    }
                    staged.add(Triple(e.name, patched.patched, ZipEntry.DEFLATED))
                }
                else -> staged.add(Triple(e.name, e.bytes, e.method))
            }
        }
        check(staged.any { it.first == "AndroidManifest.xml" }) { "template has no AndroidManifest.xml" }
        check(staged.any { it.first == "resources.arsc" }) { "template has no resources.arsc" }

        // --- 2. stage the bundle under assets/webapp/ ---
        val bundleFiles = collectBundleFiles(request.bundleDir)
        for ((rel, file) in bundleFiles) {
            val bytes = file.readBytes()
            val method = if (file.extension.lowercase() in STORED_EXTS_WITH_DOT) ZipEntry.STORED else ZipEntry.DEFLATED
            staged.add(Triple("assets/webapp/$rel", bytes, method))
            webappFiles++
            webappBytes += bytes.size
        }

        // --- 3. launcher icon ---
        if (request.iconPng != null) {
            staged.removeAll { it.first == ICON_PATH }
            staged.add(Triple(ICON_PATH, request.iconPng, ZipEntry.STORED))
        }

        // --- 4. write the aligned unsigned APK ---
        phases["surgery"] = (System.nanoTime() - tSurgery) / 1_000_000
        val tWrite = System.nanoTime()
        FileOutputStream(unsigned).use { fos ->
            val w = AlignedZipWriter(fos)
            for ((name, bytes, method) in staged.sortedBy { it.first }) {
                w.addEntry(name, bytes, method)
            }
            w.finish()
        }
        phases["write"] = (System.nanoTime() - tWrite) / 1_000_000

        // --- 5. sign (apksig preserves the alignment) ---
        val tSign = System.nanoTime()
        outApk.parentFile?.mkdirs()
        Signing.sign(unsigned, outApk, signingKey)
        phases["sign"] = (System.nanoTime() - tSign) / 1_000_000
        phases["total"] = (System.nanoTime() - tTotal) / 1_000_000
        unsigned.delete()
        return Result(outApk, removed, webappFiles, webappBytes, phases, webappScan)
    }

    private val STORED_EXTS_WITH_DOT = STORED_EXTS.map { it.removePrefix(".") }.toSet()

    /** Files to ship, as (relative path, file), in deterministic order. */
    fun collectBundleFiles(bundleDir: File): List<Pair<String, File>> {
        require(bundleDir.isDirectory) { "bundle dir missing: $bundleDir" }
        val out = ArrayList<Pair<String, File>>()
        bundleDir.walkTopDown()
            .filter { it.isFile }
            .forEach { f ->
                val rel = f.relativeTo(bundleDir).invariantSeparatorsPath
                if (f.extension.equals("orig", ignoreCase = true)) return@forEach
                // Bookkeeping files must never ship (desktop EXCLUDE list).
                // Matched by basename: a stray _meta.json in a subdir must
                // not ship either.
                if (f.name in EXCLUDE_TOP_LEVEL) return@forEach
                out.add(rel to f)
            }
        return out.sortedBy { it.first }
    }

    /** AXML manifest surgery: package, version, label, authorities, permissions. */
    fun rewriteManifest(manifestBytes: ByteArray, request: Request, removedOut: MutableList<String>): ByteArray {
        val doc = AxmlDocument.parse(manifestBytes)
        val manifest = doc.firstElement("manifest")
            ?: throw IllegalStateException("no <manifest> element")
        // package (string attr, no namespace)
        val pkgAttr = manifest.attribute("package")
            ?: throw IllegalStateException("manifest has no package attribute")
        require(pkgAttr.dataType == AxmlDocument.TYPE_STRING) { "package attr is not a string" }
        check(pkgAttr.stringValue == TEMPLATE_PACKAGE) {
            "unexpected template package: ${pkgAttr.stringValue}"
        }
        pkgAttr.setString(request.packageName)
        // versionCode (int) / versionName (string)
        val androidNs = "http://schemas.android.com/apk/res/android"
        manifest.attribute("versionCode", androidNs)?.setInt(request.versionCode)
            ?: throw IllegalStateException("manifest has no versionCode")
        manifest.attribute("versionName", androidNs)?.setString(request.versionName)
            ?: throw IllegalStateException("manifest has no versionName")
        // app label (literal string on <application>)
        val app = doc.firstElement("application")
            ?: throw IllegalStateException("no <application> element")
        app.attribute("label", androidNs)?.setString(request.appLabel)
            ?: throw IllegalStateException("application has no label")
        // Screen orientation on the launcher activity (v1.2.0): the
        // templates ship without it. Portrait = 1, landscape = 0
        // (android:screenOrientation enum, TYPE_INT_DEC).
        for (el in doc.elements()) {
            if (el.name != "activity") continue
            val nameAttr = el.attribute("name", androidNs) ?: continue
            if (nameAttr.dataType != AxmlDocument.TYPE_STRING ||
                nameAttr.stringValue != TEMPLATE_ACTIVITY
            ) continue
            val existing = el.attribute("screenOrientation", androidNs)
            if (existing != null) {
                existing.setInt(request.orientation.screenOrientationValue)
            } else {
                el.addAttribute(
                    androidNs,
                    "screenOrientation",
                    AxmlDocument.TYPE_INT_DEC,
                    request.orientation.screenOrientationValue,
                    request.orientation.label,
                )
            }
        }
        // FileProvider authorities
        for (el in doc.elements()) {
            if (el.name != "provider") continue
            val auth = el.attribute("authorities", androidNs) ?: continue
            if (auth.dataType == AxmlDocument.TYPE_STRING && auth.stringValue == TEMPLATE_PROVIDER_AUTHORITY) {
                auth.setString("${request.packageName}.fileProvider")
            }
        }
        // strip permissions down to the 4 the game needs
        val removed = doc.deleteElements { el ->
            if (el.name != "uses-permission") return@deleteElements false
            val nameAttr = el.attribute("name", androidNs) ?: return@deleteElements false
            val perm = if (nameAttr.dataType == AxmlDocument.TYPE_STRING) nameAttr.stringValue else return@deleteElements false
            if (perm in KEEP_PERMISSIONS) return@deleteElements false
            removedOut.add(perm)
            true
        }
        check(removed == removedOut.size) { "permission removal count mismatch" }
        return doc.toByteArray()
    }

    /** Launcher-icon source, in the desktop priority order. */
    fun findCover(bundleDir: File): File? {
        val root = File(bundleDir, "image.jpg")
        if (root.isFile) return root
        val cover = File(bundleDir, "assets/cover.jpg")
        if (cover.isFile) return cover
        val assets = File(bundleDir, "assets")
        if (assets.isDirectory) {
            val imgs = assets.listFiles { f ->
                f.isFile && f.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp")
            }?.toList().orEmpty()
            if (imgs.isNotEmpty()) return imgs.maxByOrNull { it.length() }
        }
        return null
    }
}
