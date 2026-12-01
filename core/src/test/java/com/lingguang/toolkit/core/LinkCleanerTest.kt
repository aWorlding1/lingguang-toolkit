package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.extract.Extractor
import com.lingguang.toolkit.core.extract.HttpHeaders
import com.lingguang.toolkit.core.extract.LinkCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Link auto-cleaning (v1.1.0) + Bug A regression (v1.1.0):
 * the raw pasted share message must never reach an HTTP header.
 */
class LinkCleanerTest {

    /** The user's exact paste (2026-11-29) — the spec case. */
    private val USER_PASTE =
        "复制此口令打开灵光👉或直接点击查看我在灵光圈发现的宝藏：\"墨痕武道\"\n" +
            "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319?sharemedium=others"

    private val ID = "CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319"
    private val CLEAN_URL = "https://www.lingguang.com/share/$ID"

    @Test
    fun `user share message cleans to single link`() {
        val c = LinkCleaner.clean(USER_PASTE)
        assertEquals(LinkCleaner.Kind.SINGLE, c.kind)
        assertEquals(ID, c.id)
        assertEquals(CLEAN_URL, c.cleanUrl)
        println("clean OK: $c")
    }

    @Test
    fun `bare share url with query and fragment`() {
        val c = LinkCleaner.clean(
            "https://www.lingguang.com/share/CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319" +
                "?sharemedium=others&foo=bar#section",
        )
        assertEquals(LinkCleaner.Kind.SINGLE, c.kind)
        assertEquals(ID, c.id)
        assertEquals(CLEAN_URL, c.cleanUrl)
    }

    @Test
    fun `bare content token`() {
        val c = LinkCleaner.clean("CONTENT-97c5042a-1009-43e9-9d08-7529447cf62319")
        assertEquals(LinkCleaner.Kind.SINGLE, c.kind)
        assertEquals(ID, c.id)
        assertEquals(CLEAN_URL, c.cleanUrl)
    }

    @Test
    fun `bare profile token`() {
        val token = "USER_PROFILE-b483d1e2-52b5-49e9-90c3-0fd9abc06e7f19"
        val c = LinkCleaner.clean(token)
        assertEquals(LinkCleaner.Kind.PROFILE, c.kind)
        assertEquals(token, c.id)
        assertEquals("https://www.lingguang.com/share/$token", c.cleanUrl)
    }

    @Test
    fun `profile homepage url with query`() {
        val token = "USER_PROFILE-b483d1e2-52b5-49e9-90c3-0fd9abc06e7f19"
        val c = LinkCleaner.clean(
            "https://www.lingguang.com/share/$token?sharemedium=others",
        )
        assertEquals(LinkCleaner.Kind.PROFILE, c.kind)
        assertEquals(token, c.id)
        assertEquals("https://www.lingguang.com/share/$token", c.cleanUrl)
    }

    @Test
    fun `whitespace newlines and trailing chinese punctuation`() {
        val c = LinkCleaner.clean(
            "  \n$CLEAN_URL。\n\n",
        )
        assertEquals(ID, c.id)
        assertEquals(CLEAN_URL, c.cleanUrl)
    }

    @Test
    fun `first link wins when several pasted`() {
        val c = LinkCleaner.clean(
            "看看这个 $CLEAN_URL 再看看这个 " +
                "https://www.lingguang.com/share/CONTENT-11111111-2222-3333-4444-555555555555",
        )
        assertEquals(ID, c.id)
    }

    @Test
    fun `no link throws a chinese error`() {
        try {
            LinkCleaner.clean("今天天气真不错，去爬山吧")
            fail("expected NoLinkException")
        } catch (e: LinkCleaner.NoLinkException) {
            assertTrue(e.message!!.contains("灵光"))
        }
        assertNull(LinkCleaner.detect("今天天气真不错"))
        assertNull(LinkCleaner.detect(""))
        assertNull(LinkCleaner.detect(null))
    }

    // ---- Bug A regression: headers ------------------------------------

    @Test
    fun `referer is built from the cleaned id only, never the raw paste`() {
        val clean = LinkCleaner.clean(USER_PASTE)
        val req = Extractor().shareInfoRequest(clean.cleanUrl, clean.id)
        val referer = req.header("Referer")
        assertEquals(CLEAN_URL, referer)
        // No header may contain any of the raw paste (Chinese, emoji, quotes).
        for (i in 0 until req.headers.size) {
            val v = req.headers.value(i)
            assertTrue("header ${req.headers.name(i)} leaks raw text: $v", !v.contains("复制"))
            assertTrue(
                "header ${req.headers.name(i)} has non-ASCII: $v",
                v.all { it == '\t' || it.code in 0x20..0x7E },
            )
        }
        println("referer OK: $referer")
    }

    @Test
    fun `header sanitizer drops non-ascii and control chars`() {
        val dirty = "复制此口令打开灵光👉\u0001https://x.com/a"
        val clean = HttpHeaders.sanitize(dirty)
        assertTrue(clean.all { it == '\t' || it.code in 0x20..0x7E })
        assertTrue(!clean.contains("复制"))
        assertEquals("https://x.com/a", clean)
        // The exact char OkHttp rejected in the phone log (0x590d = 复） is gone.
        assertTrue(!clean.contains('\u590d'))
    }

    @Test
    fun `refererFor never echoes raw input`() {
        assertEquals(CLEAN_URL, HttpHeaders.refererFor(USER_PASTE))
        assertEquals(CLEAN_URL, HttpHeaders.refererFor(ID))
        assertEquals(CLEAN_URL, HttpHeaders.refererFor(CLEAN_URL))
    }
}
