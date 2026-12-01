package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.SyncManifest
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncManifestTest {

    private fun tmpDir(prefix: String): File =
        Files.createTempDirectory(prefix).toFile()

    private fun manifest(vararg entries: SyncManifest.Entry) =
        SyncManifest.Manifest("1.4.0", 1_000L, entries.toList())

    private fun entry(path: String, content: String, mtime: Long = 1_000L) =
        SyncManifest.Entry(path, SyncManifest.sha256Hex(content.toByteArray(Charsets.UTF_8)), content.length.toLong(), mtime)

    @Test fun `build walks bundles profiles and extras`() {
        val dir = tmpDir("sync-manifest-build")
        File(dir, "bundles/a_1").mkdirs()
        File(dir, "bundles/a_1/index.html").writeText("<html/>", Charsets.UTF_8)
        File(dir, "profiles/p1").mkdirs()
        File(dir, "profiles/p1/apps.json").writeText("[]", Charsets.UTF_8)
        val m = SyncManifest.build(
            dir, mapOf("presets.json" to "[{}]".toByteArray(Charsets.UTF_8)), "1.4.0",
        )
        assertEquals(
            listOf("bundles/a_1/index.html", "presets.json", "profiles/p1/apps.json"),
            m.entries.map { it.path },
        )
        assertTrue(m.totalBytes() > 0)
    }

    @Test fun `encode decode round-trips`() {
        val m = manifest(entry("bundles/a_1/x", "hello", 1234L), entry("presets.json", "[]", 2000L))
        val back = SyncManifest.decode(SyncManifest.encode(m))!!
        assertEquals(m.appVersion, back.appVersion)
        assertEquals(m.entries, back.entries)
    }

    @Test fun `decode rejects non-manifest JSON`() {
        assertNull(SyncManifest.decode("""{"nope":1}"""))
        assertNull(SyncManifest.decode("not json"))
    }

    @Test fun `diff finds uploads downloads and nothing when identical`() {
        val a = entry("bundles/a_1/x", "v1")
        val b = entry("bundles/a_1/x", "v2")
        val c = entry("presets.json", "[]")
        val local = manifest(a, c)
        val remote = manifest(b)
        val d = SyncManifest.diff(local, remote)
        assertEquals(listOf("bundles/a_1/x", "presets.json"), d.upload.map { it.path })
        assertEquals(listOf("bundles/a_1/x"), d.download.map { it.path })
        assertTrue(d.hasChanges)
        assertFalse(SyncManifest.diff(local, local).hasChanges)
    }

    @Test fun `no baseline and both sides non-empty and different is a conflict`() {
        val local = manifest(entry("bundles/a_1/x", "local"))
        val remote = manifest(entry("bundles/a_1/x", "remote"))
        val info = SyncManifest.decideConflict(local, remote, null)
        assertEquals(SyncManifest.ConflictKind.BOTH, info.kind)
        assertEquals(1, info.localFiles)
        assertEquals(1, info.remoteFiles)
    }

    @Test fun `no baseline with empty local is remote-only`() {
        val info = SyncManifest.decideConflict(
            manifest(), manifest(entry("bundles/a_1/x", "remote")), null,
        )
        assertEquals(SyncManifest.ConflictKind.REMOTE_ONLY, info.kind)
    }

    @Test fun `only local changed since baseline is local-only`() {
        val base = manifest(entry("bundles/a_1/x", "v1"))
        val local = manifest(entry("bundles/a_1/x", "v2"))
        val info = SyncManifest.decideConflict(local, base, base)
        assertEquals(SyncManifest.ConflictKind.LOCAL_ONLY, info.kind)
    }

    @Test fun `only remote changed since baseline is remote-only`() {
        val base = manifest(entry("bundles/a_1/x", "v1"))
        val remote = manifest(entry("bundles/a_1/x", "v2"))
        val info = SyncManifest.decideConflict(base, remote, base)
        assertEquals(SyncManifest.ConflictKind.REMOTE_ONLY, info.kind)
    }

    @Test fun `both changed since baseline is a conflict`() {
        val base = manifest(entry("bundles/a_1/x", "v1"))
        val local = manifest(entry("bundles/a_1/x", "v2-local"))
        val remote = manifest(entry("bundles/a_1/x", "v2-remote"))
        val info = SyncManifest.decideConflict(local, remote, base)
        assertEquals(SyncManifest.ConflictKind.BOTH, info.kind)
        assertTrue(info.localBytes > 0 && info.remoteBytes > 0)
    }

    @Test fun `nothing changed since baseline is no conflict`() {
        val base = manifest(entry("bundles/a_1/x", "v1"))
        val info = SyncManifest.decideConflict(base, base, base)
        assertEquals(SyncManifest.ConflictKind.NONE, info.kind)
    }

    @Test fun `merge keeps the newer copy per file and both one-sided files`() {
        val local = manifest(
            entry("a", "local-newer", 3000L),
            entry("b", "only-local", 1000L),
        )
        val remote = manifest(
            entry("a", "remote-older", 2000L),
            entry("c", "only-remote", 1000L),
        )
        val plan = SyncManifest.mergePlan(local, remote)
        assertEquals(listOf("a", "b"), plan.upload.map { it.path })
        assertEquals(listOf("c"), plan.download.map { it.path })
        val merged = SyncManifest.mergedManifest(local, remote, plan)
        assertEquals("local-newer", merged.byPath()["a"]!!.let {
            // sha of the winning content
            assertEquals(SyncManifest.sha256Hex("local-newer".toByteArray()), it.sha256)
            "local-newer"
        })
        assertEquals(setOf("a", "b", "c"), merged.byPath().keys)
    }

    @Test fun `merge picks remote when remote is newer`() {
        val local = manifest(entry("a", "old", 1000L))
        val remote = manifest(entry("a", "new", 2000L))
        val plan = SyncManifest.mergePlan(local, remote)
        assertTrue(plan.upload.isEmpty())
        assertEquals(listOf("a"), plan.download.map { it.path })
    }
}
