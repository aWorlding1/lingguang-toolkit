package com.lingguang.toolkit.core.drive

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Google OAuth2 (PKCE) helpers for in-app Drive sync (v1.3.0) —
 * pure logic, no Android APIs, so it is unit-testable.
 *
 * The app talks to Google's OAuth + Drive v3 REST endpoints with plain
 * OkHttp (no Google API client libraries). The flow is the standard
 * public-client (Android) flow: authorization code + PKCE, no client
 * secret — the client ID is created once by the user in Google Cloud
 * Console (see docs/drive-sync-setup.md) and pasted into the app.
 *
 *   auth URL    https://accounts.google.com/o/oauth2/v2/auth
 *   token URL   https://oauth2.googleapis.com/token
 *   redirect    com.lingguang.toolkit:/oauth2redirect (custom scheme,
 *               caught by MainActivity's intent-filter)
 *   scope       https://www.googleapis.com/auth/drive.file
 *               (only files this app creates — the backup folder and
 *               its backup ZIP; nothing else in the user's Drive)
 */
object DriveAuth {

    const val AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth"
    const val TOKEN_URL = "https://oauth2.googleapis.com/token"
    const val REDIRECT_URI = "com.lingguang.toolkit:/oauth2redirect"
    const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    const val BACKUP_FOLDER_NAME = "灵光打包备份"
    const val BACKUP_FILE_NAME = "灵光打包_备份.zip"

    private val json = Json { ignoreUnknownKeys = true }

    data class Tokens(
        val accessToken: String,
        val refreshToken: String?,
        /** Seconds until the access token expires (from the token response). */
        val expiresInSeconds: Int,
        val tokenType: String = "Bearer",
    ) {
        fun expiresAtMillis(nowMillis: Long): Long =
            nowMillis + expiresInSeconds * 1000L
    }

    private val VERIFIER_CHARS =
        "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"

    /** PKCE code_verifier: 64 random chars from the RFC 7636 unreserved set. */
    fun codeVerifier(random: SecureRandom = SecureRandom()): String {
        val sb = StringBuilder(64)
        repeat(64) { sb.append(VERIFIER_CHARS[random.nextInt(VERIFIER_CHARS.length)]) }
        return sb.toString()
    }

    /** PKCE code_challenge (S256): base64url(SHA-256(verifier)), no padding. */
    fun codeChallenge(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    /** The user-facing Google sign-in URL (opened in the system browser). */
    fun buildAuthUrl(clientId: String, state: String, verifier: String): String =
        "$AUTH_URL?client_id=${enc(clientId)}" +
            "&redirect_uri=${enc(REDIRECT_URI)}" +
            "&response_type=code" +
            "&scope=${enc(SCOPE)}" +
            "&code_challenge=${enc(codeChallenge(verifier))}" +
            "&code_challenge_method=S256" +
            "&access_type=offline" +
            "&prompt=consent" +
            "&state=${enc(state)}"

    /** Parse the token endpoint's JSON (exchange + refresh responses). */
    fun parseTokens(body: String): Tokens? = runCatching {
        val obj = json.parseToJsonElement(body).jsonObject
        val access = obj["access_token"]?.jsonPrimitive?.content ?: return null
        Tokens(
            accessToken = access,
            refreshToken = obj["refresh_token"]?.jsonPrimitive?.content,
            expiresInSeconds = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 3600,
            tokenType = obj["token_type"]?.jsonPrimitive?.content ?: "Bearer",
        )
    }.getOrNull()

    data class RedirectResult(val code: String?, val state: String?, val error: String?)

    /** Parse the OAuth redirect URI the browser hands back to the app. */
    fun parseRedirect(uri: String): RedirectResult {
        val query = uri.substringAfter('?', "")
        val params = query.split('&').mapNotNull { part ->
            val eq = part.indexOf('=')
            if (eq <= 0) null else part.substring(0, eq) to part.substring(eq + 1)
        }.toMap()
        fun dec(v: String?): String? = v?.let {
            runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() ?: it
        }
        return RedirectResult(
            code = dec(params["code"]),
            state = dec(params["state"]),
            error = dec(params["error"]),
        )
    }
}
