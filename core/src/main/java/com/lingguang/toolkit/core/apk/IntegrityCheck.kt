package com.lingguang.toolkit.core.apk

import com.lingguang.toolkit.core.axml.AxmlDocument
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipFile

/**
 * On-device post-package verification (v1.2.0, Pro mode) — the same
 * three checks the desktop flow does, but with in-JVM code only, so
 * they run on the phone (aapt2/apksigner/zipalign do not exist there):
 *
 *  1. Manifest: parse the produced APK's AndroidManifest.xml with
 *     [AxmlDocument] and read package / versionCode / versionName /
 *     targetSdk (uses-sdk) / permissions / screenOrientation.
 *  2. Signature: [Signing.verify] (apksig — the same code the apksigner
 *     CLI uses) — v1+v2+v3.
 *  3. Alignment: walk the zip local headers and check every STORED
 *     (uncompressed) entry's data starts on a 4-byte boundary
 *     (the zipalign rule for mmap-able media).
 */
object IntegrityCheck {

    data class Report(
        val apkName: String,
        val packageName: String?,
        val versionCode: Int?,
        val versionName: String?,
        val targetSdk: Int?,
        val minSdk: Int?,
        val permissions: List<String>,
        val screenOrientation: Int?,
        val signatureVerified: Boolean,
        val v1: Boolean,
        val v2: Boolean,
        val v3: Boolean,
        val signatureErrors: List<String>,
        val aligned: Boolean,
        val alignmentErrors: List<String>,
    ) {
        val ok: Boolean get() = signatureVerified && aligned && packageName != null
        fun summaryLine(): String = buildString {
            append("包名 ${packageName ?: "?"}")
            append(" targetSdk ${targetSdk ?: "?"}")
            append(" 签名 ${if (signatureVerified) "v1=$v1 v2=$v2 v3=$v3 通过" else "失败"}")
            append(" 对齐 ${if (aligned) "通过" else "失败"}")
        }
    }

    fun verify(apk: File): Report {
        var pkg: String? = null
        var vcode: Int? = null
        var vname: String? = null
        var target: Int? = null
        var min: Int? = null
        var perms = emptyList<String>()
        var orient: Int? = null
        val ns = "http://schemas.android.com/apk/res/android"
        runCatching {
            ZipFile(apk).use { zf ->
                val manifestBytes = zf.getInputStream(zf.getEntry("AndroidManifest.xml")).readBytes()
                val doc = AxmlDocument.parse(manifestBytes)
                val manifest = doc.firstElement("manifest")
                if (manifest != null) {
                    pkg = manifest.attribute("package")?.stringValue
                    vcode = manifest.attribute("versionCode", ns)?.data
                    vname = manifest.attribute("versionName", ns)?.stringValue
                }
                doc.firstElement("uses-sdk")?.let { sdk ->
                    target = sdk.attribute("targetSdkVersion", ns)?.data
                    min = sdk.attribute("minSdkVersion", ns)?.data
                }
                perms = doc.elements().filter { it.name == "uses-permission" }
                    .mapNotNull { it.attribute("name", ns)?.stringValue }
                for (el in doc.elements()) {
                    if (el.name != "activity") continue
                    val name = el.attribute("name", ns)?.stringValue
                    if (name == ApkPackager.TEMPLATE_ACTIVITY) {
                        orient = el.attribute("screenOrientation", ns)?.data
                    }
                }
            }
        }
        val sig = runCatching { Signing.verify(apk) }.getOrNull()
        val (aligned, alignErrors) = checkAlignment(apk)
        return Report(
            apkName = apk.name,
            packageName = pkg,
            versionCode = vcode,
            versionName = vname,
            targetSdk = target,
            minSdk = min,
            permissions = perms,
            screenOrientation = orient,
            signatureVerified = sig?.verified == true,
            v1 = sig?.v1 == true,
            v2 = sig?.v2 == true,
            v3 = sig?.v3 == true,
            signatureErrors = sig?.errors ?: listOf("verify threw"),
            aligned = aligned,
            alignmentErrors = alignErrors,
        )
    }

    /** Every STORED entry's data offset must be a multiple of 4. */
    fun checkAlignment(apk: File): Pair<Boolean, List<String>> {
        val errors = ArrayList<String>()
        runCatching {
            RandomAccessFile(apk, "r").use { raf ->
                // Find End of Central Directory to get the entry count.
                val eocd = findEocd(raf) ?: return false to listOf("no End of Central Directory")
                val count = u16(eocd, 10)
                var cdOff = u32(eocd, 16).toLong()
                for (i in 0 until count) {
                    raf.seek(cdOff)
                    val header = ByteArray(46)
                    raf.readFully(header)
                    require(header[0] == 0x50.toByte() && header[1] == 0x4B.toByte()) {
                        "bad central directory signature at $cdOff"
                    }
                    val method = u16(header, 10)
                    val nameLen = u16(header, 28)
                    val extraLen = u16(header, 30)
                    val commentLen = u16(header, 32)
                    val localOff = u32(header, 42).toLong()
                    val name = ByteArray(nameLen)
                    raf.seek(cdOff + 46)
                    raf.readFully(name)
                    if (method == 0) { // STORED: data must start 4-aligned
                        raf.seek(localOff)
                        val local = ByteArray(30)
                        raf.readFully(local)
                        val lNameLen = u16(local, 26)
                        val lExtraLen = u16(local, 28)
                        val dataOff = localOff + 30 + lNameLen + lExtraLen
                        if (dataOff % 4 != 0L) {
                            errors.add("${String(name, Charsets.UTF_8)} data at $dataOff (not 4-aligned)")
                        }
                    }
                    cdOff += 46L + nameLen + extraLen + commentLen
                }
            }
        }.onFailure { return false to listOf("alignment check failed: ${it.message}") }
        return errors.isEmpty() to errors
    }

    private fun findEocd(raf: RandomAccessFile): ByteArray? {
        val len = raf.length()
        val tail = minOf(len, 65557L).toInt()
        val buf = ByteArray(tail)
        raf.seek(len - tail)
        raf.readFully(buf)
        for (i in tail - 22 downTo 0) {
            if (buf[i] == 0x50.toByte() && buf[i + 1] == 0x4B.toByte() &&
                buf[i + 2] == 0x05.toByte() && buf[i + 3] == 0x06.toByte()
            ) {
                return buf.copyOfRange(i, i + 22)
            }
        }
        return null
    }

    private fun u16(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8)

    private fun u32(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xFF) or ((b[off + 1].toInt() and 0xFF) shl 8) or
            ((b[off + 2].toInt() and 0xFF) shl 16) or ((b[off + 3].toInt() and 0xFF) shl 24)
}
