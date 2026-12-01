package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.ProfileApp
import com.lingguang.toolkit.core.extract.Recheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecheckTest {

    private fun app(id: String, name: String) = ProfileApp(
        index = 1, contentId = id, contentType = "FLASH_APP",
        relatedBizId = null, appName = name, title = name,
        artifactId = null, instanceId = null, version = "1",
        packageUrl = "https://example.invalid/$id", coverImage = null,
        summary = null, createTimeMillis = null, createTimeText = null,
        praiseCount = null, favoriteCount = null, replyCount = null,
        remixCount = null, status = null, coverLocal = null, rawCard = null,
    )

    @Test fun `new apps are detected and notify`() {
        val out = Recheck.evaluate(
            setOf("A", "B"),
            listOf(app("A", "甲"), app("B", "乙"), app("C", "丙")),
        )
        assertEquals(listOf("C"), out.newApps.map { it.contentId })
        assertTrue(out.shouldNotify)
        assertEquals(setOf("A", "B", "C"), out.mergedKnownIds)
    }

    @Test fun `no new apps means no notification`() {
        val out = Recheck.evaluate(
            setOf("A", "B"),
            listOf(app("A", "甲"), app("B", "乙")),
        )
        assertTrue(out.newApps.isEmpty())
        assertFalse(out.shouldNotify)
        assertEquals(setOf("A", "B"), out.mergedKnownIds)
    }

    @Test fun `empty known set seeds silently and never notifies`() {
        // First check after following (or after a restore): every app
        // the author already has must NOT produce a notification.
        val out = Recheck.evaluate(
            emptySet(),
            listOf(app("A", "甲"), app("B", "乙")),
        )
        assertTrue(out.newApps.isEmpty())
        assertFalse(out.shouldNotify)
        assertEquals(setOf("A", "B"), out.mergedKnownIds)
    }

    @Test fun `removed apps stay in the merged set`() {
        val out = Recheck.evaluate(
            setOf("A", "B", "GONE"),
            listOf(app("A", "甲")),
        )
        assertTrue(out.newApps.isEmpty())
        assertFalse(out.shouldNotify)
        assertTrue(out.mergedKnownIds.contains("GONE"))
    }
}
