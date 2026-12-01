package com.lingguang.toolkit.core.extract

/**
 * Defense in depth for HTTP header values (Bug A, v1.1.0).
 *
 * Root cause of the v1.0.0 phone failure: the raw pasted share message
 * ("复制此口令打开灵光👉…") was put into the HTTP Referer header and
 * OkHttp rejected it ("Unexpected char 0x590d at 0 in Referer value").
 *
 * Two rules, enforced here and in Extractor:
 *  1. The Referer is ALWAYS rebuilt from the parsed share id only —
 *     exactly "https://www.lingguang.com/share/<id>" — never from raw
 *     user input, never from a URL that still carries a query string.
 *  2. Every header value passes through [sanitize] before it reaches
 *     OkHttp: OkHttp accepts only visible ASCII (0x20–0x7E) plus tab in
 *     header values, so anything else is dropped, never sent.
 */
object HttpHeaders {

    /** Keep only what OkHttp accepts in a header value; drop the rest. */
    fun sanitize(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            if (ch == '\t' || ch.code in 0x20..0x7E) sb.append(ch)
        }
        return sb.toString().trim()
    }

    /** Referer for a share URL or bare token: rebuilt from the id only. */
    fun refererFor(shareUrlOrToken: String): String {
        val clean = LinkCleaner.clean(shareUrlOrToken)
        return clean.cleanUrl
    }
}
