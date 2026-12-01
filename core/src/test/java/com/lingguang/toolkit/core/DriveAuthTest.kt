package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.drive.DriveAuth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveAuthTest {

    @Test fun `S256 challenge matches the RFC 7636 test vector`() {
        // RFC 7636 Appendix B: verifier dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk
        // -> challenge E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM.
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            DriveAuth.codeChallenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test fun `code verifier is 64 unreserved chars`() {
        val v = DriveAuth.codeVerifier()
        assertEquals(64, v.length)
        assertTrue(v.all { it.isLetterOrDigit() || it in "-._~" })
        assertTrue(DriveAuth.codeVerifier() != v)
    }

    @Test fun `auth url carries every required parameter`() {
        val url = DriveAuth.buildAuthUrl("CLIENT.apps.googleusercontent.com", "state-1", "verifier-abc")
        assertTrue(url.startsWith("https://accounts.google.com/o/oauth2/v2/auth?"))
        assertTrue(url.contains("client_id=CLIENT.apps.googleusercontent.com"))
        assertTrue(url.contains("response_type=code"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("access_type=offline"))
        assertTrue(url.contains("prompt=consent"))
        assertTrue(url.contains("state=state-1"))
        assertTrue(url.contains("scope=" + java.net.URLEncoder.encode(DriveAuth.SCOPE, "UTF-8")))
        assertTrue(url.contains("redirect_uri=" + java.net.URLEncoder.encode(DriveAuth.REDIRECT_URI, "UTF-8")))
        // The challenge in the URL is the S256 of the verifier, not the verifier itself.
        assertTrue(!url.contains("verifier-abc"))
    }

    @Test fun `token response parses access and refresh tokens`() {
        val tokens = DriveAuth.parseTokens(
            """{"access_token":"ya29.a","expires_in":3599,"refresh_token":"1//0e","token_type":"Bearer"}""",
        )!!
        assertEquals("ya29.a", tokens.accessToken)
        assertEquals("1//0e", tokens.refreshToken)
        assertEquals(3599, tokens.expiresInSeconds)
        assertEquals("Bearer", tokens.tokenType)
    }

    @Test fun `token response without refresh token still parses`() {
        val tokens = DriveAuth.parseTokens("""{"access_token":"ya29.b","expires_in":3600}""")!!
        assertEquals("ya29.b", tokens.accessToken)
        assertNull(tokens.refreshToken)
    }

    @Test fun `bad token json returns null`() {
        assertNull(DriveAuth.parseTokens("not json"))
        assertNull(DriveAuth.parseTokens("""{"error":"invalid_grant"}"""))
    }

    @Test fun `redirect uri parses code state and error`() {
        val ok = DriveAuth.parseRedirect("com.lingguang.toolkit:/oauth2redirect?code=4%2F0A&state=s1")
        assertEquals("4/0A", ok.code)
        assertEquals("s1", ok.state)
        assertNull(ok.error)
        val err = DriveAuth.parseRedirect("com.lingguang.toolkit:/oauth2redirect?error=access_denied&state=s1")
        assertNull(err.code)
        assertEquals("access_denied", err.error)
    }
}
