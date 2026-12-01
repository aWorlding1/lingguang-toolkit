package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.library.BundleLibrary
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BundleLibraryTest {

    @Test
    fun `splitName separates segment and version`() {
        assertEquals("meizhuangdian" to "33", BundleLibrary.splitName("meizhuangdian_33"))
        assertEquals("meizhuangdian_33_v2" to null, BundleLibrary.splitName("meizhuangdian_33_v2"))
        assertEquals("plain" to null, BundleLibrary.splitName("plain"))
    }

    @Test
    fun `versioned dir keeps old bundles instead of overwriting`() {
        val root = File("build/library-test").apply { deleteRecursively(); mkdirs() }
        val bundles = File(root, "bundles").apply { mkdirs() }
        val first = BundleLibrary.versionedBundleDir(bundles, "meizhuangdian", "33")
        assertEquals("meizhuangdian_33", first.name)
        first.mkdirs()
        val second = BundleLibrary.versionedBundleDir(bundles, "meizhuangdian", "33")
        assertEquals("meizhuangdian_33_v2", second.name)
        second.mkdirs()
        val third = BundleLibrary.versionedBundleDir(bundles, "meizhuangdian", "33")
        assertEquals("meizhuangdian_33_v3", third.name)
        assertEquals(
            listOf("meizhuangdian_33", "meizhuangdian_33_v2"),
            BundleLibrary.listVersions(bundles, "meizhuangdian").map { it.name },
        )
    }

    @Test
    fun `findExisting matches by name and by contentId in meta`() {
        val root = File("build/library-test2").apply { deleteRecursively(); mkdirs() }
        val bundles = File(root, "bundles").apply { mkdirs() }
        val dir = File(bundles, "meizhuangdian_33").apply { mkdirs() }
        File(dir, "_meta.json").writeText(
            """{"contentId":"FLASH_APP-0001010863","appName":"美妆店模拟器"}""",
        )
        File(dir, "index.html").writeText("<html></html>")
        // Same segment+version matches by name.
        assertEquals(dir, BundleLibrary.findExisting(bundles, "美妆店模拟器", "33", null))
        // Different version still matches by contentId.
        assertEquals(
            dir,
            BundleLibrary.findExisting(bundles, "美妆店模拟器", "34", "FLASH_APP-0001010863"),
        )
        // Unknown app: no match.
        assertNull(BundleLibrary.findExisting(bundles, "不存在的应用", "1", "FLASH_APP-999"))
    }

    @Test
    fun `scanBundles and storageStats count files and bytes`() {
        val root = File("build/library-test3").apply { deleteRecursively(); mkdirs() }
        val bundles = File(root, "bundles").apply { mkdirs() }
        val dir = File(bundles, "app_1").apply { mkdirs() }
        File(dir, "a.js").writeBytes(ByteArray(100))
        File(dir, "image.jpg").writeBytes(ByteArray(200))
        val outputs = File(root, "output").apply { mkdirs() }
        File(outputs, "app.apk").writeBytes(ByteArray(1000))
        val scanned = BundleLibrary.scanBundles(bundles)
        assertEquals(1, scanned.size)
        assertEquals(2, scanned[0].files)
        assertEquals(300L, scanned[0].bytes)
        val stats = BundleLibrary.storageStats(bundles, outputs)
        assertEquals(300L, stats.bundleBytes)
        assertEquals(1000L, stats.outputBytes)
        assertEquals(1300L, stats.totalBytes)
        assertEquals(1, stats.outputCount)
        assertEquals("1.3 KB", BundleLibrary.formatSize(1300))
        assertEquals("2.0 MB", BundleLibrary.formatSize(2 * 1024 * 1024))
    }
}
