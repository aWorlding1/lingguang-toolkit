package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.DriveBackup
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveBackupTest {

    private fun tmpDir(prefix: String): File =
        Files.createTempDirectory(prefix).toFile()

    @Test fun `build and restore round-trips bundles profiles and extras`() {
        val src = tmpDir("drive-backup-src")
        File(src, "bundles/meizhuangdian_33").mkdirs()
        File(src, "bundles/meizhuangdian_33/index.html").writeText("<html/>", Charsets.UTF_8)
        File(src, "bundles/meizhuangdian_33/_meta.json").writeText("{}", Charsets.UTF_8)
        File(src, "profiles/author1").mkdirs()
        File(src, "profiles/author1/apps.json").writeText("[]", Charsets.UTF_8)
        val extras = mapOf(
            "presets.json" to "[{\"name\":\"默认\"}]".toByteArray(Charsets.UTF_8),
            "authors.json" to "[]".toByteArray(Charsets.UTF_8),
            "history.json" to "".toByteArray(Charsets.UTF_8),
            "settings.json" to "{}".toByteArray(Charsets.UTF_8),
        )
        val zip = File(src, "out.zip")
        DriveBackup.buildBackup(src, extras, zip, "1.3.0")

        val manifest = DriveBackup.readManifest(zip)!!
        assertEquals("1.3.0", manifest.appVersion)
        assertTrue(manifest.files.contains("bundles/meizhuangdian_33/index.html"))
        assertTrue(manifest.files.contains("profiles/author1/apps.json"))
        assertTrue(manifest.files.contains("presets.json"))

        val dst = tmpDir("drive-backup-dst")
        val seenExtras = mutableMapOf<String, ByteArray>()
        val report = DriveBackup.restoreBackup(zip, dst) { name, bytes ->
            seenExtras[name] = bytes
        }
        assertEquals(3, report.restoredFiles)
        assertEquals(listOf("authors.json", "history.json", "presets.json", "settings.json"), report.restoredExtras.sorted())
        assertTrue(report.skipped.isEmpty())
        assertEquals("<html/>", File(dst, "bundles/meizhuangdian_33/index.html").readText(Charsets.UTF_8))
        assertEquals("[{\"name\":\"默认\"}]", seenExtras["presets.json"]!!.toString(Charsets.UTF_8))
    }

    @Test fun `restore rejects path traversal entries`() {
        val src = tmpDir("drive-backup-evil")
        val zip = File(src, "evil.zip")
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(zip)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("../escape.txt"))
            zos.write("x".toByteArray())
            zos.closeEntry()
            zos.putNextEntry(java.util.zip.ZipEntry("bundles/ok/index.html"))
            zos.write("ok".toByteArray())
            zos.closeEntry()
        }
        val dst = tmpDir("drive-backup-evil-dst")
        val report = DriveBackup.restoreBackup(zip, dst) { _, _ -> }
        assertEquals(1, report.restoredFiles)
        assertTrue(report.skipped.contains("../escape.txt"))
        assertTrue(!File(src.parentFile, "escape.txt").exists())
    }

    @Test fun `older backup without extras restores what it has`() {
        val src = tmpDir("drive-backup-old")
        val zip = File(src, "old.zip")
        java.util.zip.ZipOutputStream(java.io.FileOutputStream(zip)).use { zos ->
            zos.putNextEntry(java.util.zip.ZipEntry("bundles/a_1/index.html"))
            zos.write("x".toByteArray())
            zos.closeEntry()
        }
        val dst = tmpDir("drive-backup-old-dst")
        val report = DriveBackup.restoreBackup(zip, dst) { _, _ -> }
        assertEquals(1, report.restoredFiles)
        assertTrue(report.restoredExtras.isEmpty())
        assertEquals("x", File(dst, "bundles/a_1/index.html").readText(Charsets.UTF_8))
    }
}
