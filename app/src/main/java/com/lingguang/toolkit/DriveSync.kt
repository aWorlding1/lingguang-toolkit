package com.lingguang.toolkit

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.lingguang.toolkit.core.drive.DeletePropagation
import com.lingguang.toolkit.core.drive.DriveAuth
import com.lingguang.toolkit.core.drive.DriveBackup
import com.lingguang.toolkit.core.drive.PerFileConflict
import com.lingguang.toolkit.core.drive.SyncManifest
import java.io.File
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer

/**
 * In-app Google Drive sync (v1.3.0) — the app's own backup folder.
 *
 * Design (deliberate, see README + docs/drive-sync-setup.md):
 * - Talks to Google's OAuth2 + Drive v3 REST endpoints with plain
 *   OkHttp — no Google API client libraries, no google-services.json.
 * - Public-client OAuth flow (authorization code + PKCE, no client
 *   secret). The OAuth client ID is created once by the USER in
 *   Google Cloud Console (Android client, package
 *   com.lingguang.toolkit + the install's SHA-1) and pasted into the
 *   app — the app never hardcodes any account, client ID, or folder.
 *   Without that one-time setup the sync screen says so and the
 *   local backup ZIP (LibraryActivity) still works.
 * - Scope is drive.file: the app only ever sees files it created
 *   itself (its backup folder + the backup ZIP inside it).
 * - Tokens live in EncryptedSharedPreferences; the backup folder is
 *   created on first sync ("灵光打包备份" in Drive root) or picked by
 *   the user (paste a folder ID). Manual sync button + optional
 *   auto-sync after each completed job.
 *
 * Everything here is blocking OkHttp — callers run it on a background
 * thread (DriveSyncActivity / MainActivity's executor).
 */
object DriveSync {

    private const val PREFS = "drive_sync"
    private const val TOKENS_PREFS = "drive_tokens"
    private const val KEY_CLIENT_ID = "client_id"
    private const val KEY_FOLDER_ID = "folder_id"
    private const val KEY_FOLDER_NAME = "folder_name"
    private const val KEY_AUTO_SYNC = "auto_sync"
    private const val KEY_LAST_SYNC = "last_sync_millis"
    private const val KEY_LAST_RESULT = "last_sync_result"
    private const val KEY_ACCOUNT = "account_email"
    private const val KEY_PENDING_STATE = "pending_state"
    private const val KEY_PENDING_VERIFIER = "pending_verifier"
    /** v1.4.0: the last-synced manifest (JSON) — the baseline the
     * incremental diff + conflict decision compare against. */
    private const val KEY_LAST_SYNC_MANIFEST = "last_sync_manifest"

    private val json = Json { ignoreUnknownKeys = true }

    class DriveException(message: String) : Exception(message)

    data class SyncResult(val ok: Boolean, val message: String)

    // ---------------------------------------------------------------- prefs

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun tokensPrefs(context: Context): SharedPreferences {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            context, TOKENS_PREFS, masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    fun getClientId(context: Context): String =
        prefs(context).getString(KEY_CLIENT_ID, "") ?: ""

    fun setClientId(context: Context, clientId: String) {
        prefs(context).edit().putString(KEY_CLIENT_ID, clientId.trim()).apply()
    }

    fun isConfigured(context: Context): Boolean = getClientId(context).isNotBlank()

    fun getFolderId(context: Context): String =
        prefs(context).getString(KEY_FOLDER_ID, "") ?: ""

    fun setFolderId(context: Context, folderId: String) {
        prefs(context).edit().putString(KEY_FOLDER_ID, folderId.trim()).apply()
    }

    fun getFolderName(context: Context): String =
        prefs(context).getString(KEY_FOLDER_NAME, DriveAuth.BACKUP_FOLDER_NAME)
            ?: DriveAuth.BACKUP_FOLDER_NAME

    fun isAutoSyncEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SYNC, false)

    fun setAutoSyncEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SYNC, enabled).apply()
    }

    fun getLastSyncMillis(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SYNC, 0L)

    fun getLastSyncResult(context: Context): String =
        prefs(context).getString(KEY_LAST_RESULT, "") ?: ""

    fun getAccountEmail(context: Context): String =
        prefs(context).getString(KEY_ACCOUNT, "") ?: ""

    fun isSignedIn(context: Context): Boolean {
        val tokens = tokensPrefs(context)
        return !tokens.getString("refresh_token", null).isNullOrBlank()
    }

    fun signOut(context: Context) {
        tokensPrefs(context).edit().clear().apply()
        prefs(context).edit()
            .remove(KEY_ACCOUNT).remove(KEY_LAST_SYNC).remove(KEY_LAST_RESULT)
            .apply()
    }

    private fun recordSync(context: Context, ok: Boolean, message: String) {
        prefs(context).edit()
            .putLong(KEY_LAST_SYNC, System.currentTimeMillis())
            .putString(KEY_LAST_RESULT, message)
            .apply()
    }

    // ---------------------------------------------------------------- OAuth

    /** Start sign-in: returns the Google auth URL for the system browser. */
    fun beginAuth(context: Context): String {
        val clientId = getClientId(context)
        require(clientId.isNotBlank()) { "请先填写 OAuth 客户端 ID（见设置说明）" }
        val state = UUID.randomUUID().toString()
        val verifier = DriveAuth.codeVerifier()
        prefs(context).edit()
            .putString(KEY_PENDING_STATE, state)
            .putString(KEY_PENDING_VERIFIER, verifier)
            .apply()
        return DriveAuth.buildAuthUrl(clientId, state, verifier)
    }

    /** Handle the redirect URI the browser hands back (MainActivity). */
    fun handleAuthRedirect(context: Context, uri: Uri): SyncResult {
        val parsed = DriveAuth.parseRedirect(uri.toString())
        if (parsed.error != null) return SyncResult(false, "登录被拒绝：${parsed.error}")
        val code = parsed.code ?: return SyncResult(false, "登录回调里没有授权码")
        val expectedState = prefs(context).getString(KEY_PENDING_STATE, null)
        if (expectedState == null || parsed.state != expectedState) {
            return SyncResult(false, "登录回调校验失败（state 不一致），请重新登录")
        }
        val verifier = prefs(context).getString(KEY_PENDING_VERIFIER, null)
            ?: return SyncResult(false, "登录会话已过期，请重新登录")
        val client = OkHttpClient.Builder().build()
        val body = FormBody.Builder()
            .add("code", code)
            .add("client_id", getClientId(context))
            .add("code_verifier", verifier)
            .add("redirect_uri", DriveAuth.REDIRECT_URI)
            .add("grant_type", "authorization_code")
            .build()
        val resp = postForm(client, DriveAuth.TOKEN_URL, body)
            ?: return SyncResult(false, "换取令牌失败（无响应）")
        val tokens = DriveAuth.parseTokens(resp)
            ?: return SyncResult(false, "换取令牌失败：$resp")
        storeTokens(context, tokens)
        prefs(context).edit()
            .remove(KEY_PENDING_STATE).remove(KEY_PENDING_VERIFIER).apply()
        // Best-effort account email (drive.file scope may not include it).
        val email = runCatching { fetchAccountEmail(client, tokens.accessToken) }.getOrNull()
        if (email != null) {
            prefs(context).edit().putString(KEY_ACCOUNT, email).apply()
        }
        return SyncResult(true, if (email != null) "已连接 Google Drive：$email" else "已连接 Google Drive")
    }

    private fun storeTokens(context: Context, tokens: DriveAuth.Tokens) {
        tokensPrefs(context).edit()
            .putString("access_token", tokens.accessToken)
            .putString("refresh_token", tokens.refreshToken ?: tokensPrefs(context).getString("refresh_token", null))
            .putLong("access_expires_at", tokens.expiresAtMillis(System.currentTimeMillis()))
            .apply()
    }

    /** A usable access token (refreshing first when it is stale). Null = sign in again. */
    fun accessToken(context: Context): String? {
        val tokens = tokensPrefs(context)
        val access = tokens.getString("access_token", null)
        val expiresAt = tokens.getLong("access_expires_at", 0L)
        if (!access.isNullOrBlank() && System.currentTimeMillis() < expiresAt - 60_000) {
            return access
        }
        val refresh = tokens.getString("refresh_token", null) ?: return null
        val client = OkHttpClient.Builder().build()
        val body = FormBody.Builder()
            .add("client_id", getClientId(context))
            .add("refresh_token", refresh)
            .add("grant_type", "refresh_token")
            .build()
        val resp = postForm(client, DriveAuth.TOKEN_URL, body) ?: return null
        val newTokens = DriveAuth.parseTokens(resp) ?: return null
        storeTokens(context, newTokens)
        return newTokens.accessToken
    }

    private fun postForm(client: OkHttpClient, url: String, body: FormBody): String? {
        val req = Request.Builder().url(url).post(body).build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun fetchAccountEmail(client: OkHttpClient, accessToken: String): String? {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)")
            .header("Authorization", "Bearer $accessToken")
            .build()
        val body = runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull() ?: return null
        return json.parseToJsonElement(body).jsonObject["user"]
            ?.jsonObject?.get("emailAddress")?.jsonPrimitive?.contentOrNull
    }

    // ---------------------------------------------------------------- Drive v3

    private fun driveGet(client: OkHttpClient, token: String, url: String): String? {
        val req = Request.Builder().url(url)
            .header("Authorization", "Bearer $token").build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    private fun drivePostJson(client: OkHttpClient, token: String, url: String, jsonBody: String): String? {
        val req = Request.Builder().url(url)
            .header("Authorization", "Bearer $token")
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        }.getOrNull()
    }

    /** Find a file by name inside a parent folder (null when absent). */
    private fun findFile(client: OkHttpClient, token: String, parentId: String, name: String): String? {
        val q = "'$parentId' in parents and name = '${name.replace("'", "\\'")}' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(q, "UTF-8")}" +
            "&fields=files(id,name,modifiedTime,size)&pageSize=5"
        val body = driveGet(client, token, url) ?: return null
        return json.parseToJsonElement(body).jsonObject["files"]?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
    }

    private fun createFolder(client: OkHttpClient, token: String, name: String): String? {
        val body = drivePostJson(
            client, token,
            "https://www.googleapis.com/drive/v3/files",
            """{"name":"$name","mimeType":"application/vnd.google-apps.folder"}""",
        ) ?: return null
        return json.parseToJsonElement(body).jsonObject["id"]
            ?.jsonPrimitive?.contentOrNull
    }

    /** Ensure the backup folder exists; returns its id (persisted). */
    private fun ensureBackupFolder(context: Context, client: OkHttpClient, token: String): String {
        val existing = getFolderId(context)
        if (existing.isNotBlank()) return existing
        val id = createFolder(client, token, DriveAuth.BACKUP_FOLDER_NAME)
            ?: throw DriveException("无法在 Drive 创建备份文件夹")
        setFolderId(context, id)
        prefs(context).edit().putString(KEY_FOLDER_NAME, DriveAuth.BACKUP_FOLDER_NAME).apply()
        return id
    }

    /** Upload (or replace) the backup ZIP in the backup folder. */
    fun syncUp(
        context: Context,
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        appVersion: String,
    ): SyncResult {
        return try {
            val token = accessToken(context) ?: return SyncResult(false, "未登录 Google Drive，请先连接")
            val client = OkHttpClient.Builder().build()
            val folderId = ensureBackupFolder(context, client, token)
            val staged = File(context.cacheDir, DriveAuth.BACKUP_FILE_NAME)
            DriveBackup.buildBackup(filesDir, extraFiles, staged, appVersion)
            val bytes = staged.readBytes()
            val existingId = findFile(client, token, folderId, DriveAuth.BACKUP_FILE_NAME)
            if (existingId != null) {
                // Replace the previous backup (media upload, PATCH).
                val req = Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=media")
                    .header("Authorization", "Bearer $token")
                    .patch(bytes.toRequestBody("application/zip".toMediaType()))
                    .build()
                val ok = runCatching {
                    client.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (!ok) throw DriveException("更新 Drive 备份失败")
            } else {
                val metadata = """{"name":"${DriveAuth.BACKUP_FILE_NAME}","parents":["$folderId"]}"""
                val multipart = MultipartBody.Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart(
                        "metadata", null,
                        metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()),
                    )
                    .addFormDataPart(
                        "media", DriveAuth.BACKUP_FILE_NAME,
                        bytes.toRequestBody("application/zip".toMediaType()),
                    )
                    .build()
                val req = Request.Builder()
                    .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
                    .header("Authorization", "Bearer $token")
                    .post(multipart)
                    .build()
                val ok = runCatching {
                    client.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (!ok) throw DriveException("上传 Drive 备份失败")
            }
            staged.delete()
            val msg = "已同步到 Drive（${bytes.size / 1024} KB）"
            recordSync(context, true, msg)
            SyncResult(true, msg)
        } catch (e: Exception) {
            val msg = "同步失败：${e.message}"
            recordSync(context, false, msg)
            SyncResult(false, msg)
        }
    }

    /** Download the latest backup ZIP from Drive and restore it. */
    fun syncDown(
        context: Context,
        filesDir: File,
        onExtraFile: (String, ByteArray) -> Unit,
    ): SyncResult {
        return try {
            val token = accessToken(context) ?: return SyncResult(false, "未登录 Google Drive，请先连接")
            val client = OkHttpClient.Builder().build()
            val folderId = getFolderId(context)
            if (folderId.isBlank()) return SyncResult(false, "Drive 里还没有备份文件夹")
            val fileId = findFile(client, token, folderId, DriveAuth.BACKUP_FILE_NAME)
                ?: return SyncResult(false, "Drive 里没有找到备份文件")
            val req = Request.Builder()
                .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
                .header("Authorization", "Bearer $token")
                .build()
            val bytes = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) null else resp.body?.bytes()
                }
            }.getOrNull() ?: return SyncResult(false, "下载 Drive 备份失败")
            val staged = File(context.cacheDir, "drive-restore.zip")
            staged.writeBytes(bytes)
            val report = DriveBackup.restoreBackup(staged, filesDir, onExtraFile)
            staged.delete()
            val msg = "已从 Drive 恢复：${report.restoredFiles} 个文件，${report.restoredExtras.size} 项设置"
            recordSync(context, true, msg)
            SyncResult(true, msg)
        } catch (e: Exception) {
            val msg = "恢复失败：${e.message}"
            recordSync(context, false, msg)
            SyncResult(false, msg)
        }
    }

    // ------------------------------------------------------- incremental sync (v1.4.0)

    /** How the user resolves a both-sides-changed conflict. */
    enum class ConflictChoice { USE_REMOTE, USE_LOCAL, MERGE }

    data class IncrementalResult(
        val ok: Boolean,
        val message: String,
        /** Non-null when the sync stopped for a conflict decision. */
        val conflict: SyncManifest.ConflictInfo? = null,
        val uploaded: Int = 0,
        val downloaded: Int = 0,
        /** v1.5.0: files deleted by the opt-in delete propagation. */
        val deletedOnDrive: Int = 0,
        val deletedLocally: Int = 0,
        /** v1.6.0: files the auto-merge resolved (newer-mtime wins). */
        val merged: List<String> = emptyList(),
        /** v1.6.0: conflicts the auto-merge could not resolve (manual screen). */
        val deferredConflicts: List<String> = emptyList(),
        /** v1.6.0: deletions seen but never auto-applied. */
        val skippedDeletions: List<String> = emptyList(),
        /** v1.8.0: the three manifests behind a BOTH conflict, so
         * the manual screen can preview the per-file picks (pure
         * PerFileConflict.preview, no re-diff / no Drive fetch).
         * Null on every non-conflict return. */
        val local: SyncManifest.Manifest? = null,
        val remote: SyncManifest.Manifest? = null,
        val lastSynced: SyncManifest.Manifest? = null,
    )

    /**
     * v1.5.0: per-file progress during a sync — the sync screen shows
     * the current file name, count (index/total, 1-based), bytes done
     * so far and total bytes. Called on the background thread; the
     * activity posts to the UI thread.
     */
    fun interface SyncProgressListener {
        fun onProgress(file: String, index: Int, total: Int, bytesDone: Long, bytesTotal: Long)
    }

    /** v1.5.0: thrown when the user cancels a sync (see [syncNow]). */
    class SyncCancelledException : Exception("同步已取消")

    /**
     * v1.5.0: tracks one sync's file-by-file progress + cancellation.
     * Counts only fully transferred files: a file whose upload is
     * aborted mid-stream (the cancelling request body throws) never
     * reaches [uploadDone], so it is never recorded as synced.
     */
    private class SyncProgressTracker(
        val totalFiles: Int,
        val totalBytes: Long,
        val onProgress: SyncProgressListener?,
        val isCancelled: (() -> Boolean)?,
    ) {
        var doneFiles = 0
        var doneBytes = 0L
        val completedUploads = ArrayList<SyncManifest.Entry>()
        val completedDownloads = ArrayList<SyncManifest.Entry>()
        // v1.10.0 hardening: transfers that failed — the sync must
        // record a PARTIAL manifest (baseline + completed only) and
        // report these paths, never the full result manifest. A
        // failed file recorded as synced is never retried.
        val failedUploads = ArrayList<SyncManifest.Entry>()
        val failedDownloads = ArrayList<SyncManifest.Entry>()
        val failedPaths: List<String>
            get() = (failedUploads.map { it.path } + failedDownloads.map { it.path }).sorted()

        fun checkCancelled() {
            if (isCancelled?.invoke() == true) throw SyncCancelledException()
        }

        fun fileStarted(path: String) {
            checkCancelled()
            onProgress?.onProgress(path, doneFiles + 1, totalFiles, doneBytes, totalBytes)
        }

        fun uploadDone(entry: SyncManifest.Entry) {
            doneFiles++
            doneBytes += entry.size
            completedUploads.add(entry)
            onProgress?.onProgress(entry.path, doneFiles, totalFiles, doneBytes, totalBytes)
        }

        fun uploadFailed(entry: SyncManifest.Entry) {
            failedUploads.add(entry)
        }

        fun downloadFailed(entry: SyncManifest.Entry) {
            failedDownloads.add(entry)
        }

        fun downloadDone(entry: SyncManifest.Entry) {
            doneFiles++
            doneBytes += entry.size
            completedDownloads.add(entry)
            onProgress?.onProgress(entry.path, doneFiles, totalFiles, doneBytes, totalBytes)
        }
    }

    private data class DriveFileInfo(
        val id: String,
        val name: String,
        val modifiedMillis: Long,
        val size: Long,
    )

    private fun getLastSyncedManifest(context: Context): SyncManifest.Manifest? {
        val raw = prefs(context).getString(KEY_LAST_SYNC_MANIFEST, null) ?: return null
        return SyncManifest.decode(raw)
    }

    private fun setLastSyncedManifest(context: Context, manifest: SyncManifest.Manifest) {
        prefs(context).edit().putString(KEY_LAST_SYNC_MANIFEST, SyncManifest.encode(manifest)).apply()
    }

    private fun findFileInfo(client: OkHttpClient, token: String, parentId: String, name: String): DriveFileInfo? {
        val q = "'$parentId' in parents and name = '${name.replace("'", "\\'")}' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(q, "UTF-8")}" +
            "&fields=files(id,name,modifiedTime,size)&pageSize=5"
        val body = driveGet(client, token, url) ?: return null
        val obj = json.parseToJsonElement(body).jsonObject["files"]?.jsonArray?.firstOrNull()?.jsonObject
            ?: return null
        val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return null
        val modified = obj["modifiedTime"]?.jsonPrimitive?.contentOrNull?.let { parseRfc3339(it) } ?: 0L
        val size = obj["size"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        return DriveFileInfo(id, obj["name"]?.jsonPrimitive?.contentOrNull ?: name, modified, size)
    }

    /** Parse an RFC 3339 timestamp ("2026-11-29T10:00:00.000Z") to epoch millis. */
    private fun parseRfc3339(text: String): Long = runCatching {
        java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli()
    }.getOrElse { 0L }

    private fun ensureSubfolder(client: OkHttpClient, token: String, parentId: String, name: String): String {
        val q = "'$parentId' in parents and name = '${name.replace("'", "\\'")}' " +
            "and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val url = "https://www.googleapis.com/drive/v3/files?q=${java.net.URLEncoder.encode(q, "UTF-8")}" +
            "&fields=files(id)&pageSize=5"
        val body = driveGet(client, token, url)
        val existing = body?.let {
            json.parseToJsonElement(it).jsonObject["files"]?.jsonArray
                ?.firstOrNull()?.jsonObject?.get("id")?.jsonPrimitive?.contentOrNull
        }
        if (existing != null) return existing
        return createFolderIn(client, token, parentId, name)
            ?: throw DriveException("无法在 Drive 创建文件夹 $name")
    }

    private fun createFolderIn(client: OkHttpClient, token: String, parentId: String, name: String): String? {
        val body = drivePostJson(
            client, token,
            "https://www.googleapis.com/drive/v3/files",
            """{"name":"$name","mimeType":"application/vnd.google-apps.folder","parents":["$parentId"]}""",
        ) ?: return null
        return json.parseToJsonElement(body).jsonObject["id"]?.jsonPrimitive?.contentOrNull
    }

    /** Resolve the Drive folder for a manifest path's parent dirs ("" = the backup folder itself). */
    private fun folderForPath(client: OkHttpClient, token: String, backupFolderId: String, path: String): String {
        val parts = path.substringBeforeLast('/', "").split('/').filter { it.isNotEmpty() }
        var current = backupFolderId
        for (part in parts) current = ensureSubfolder(client, token, current, part)
        return current
    }

    /**
     * v1.5.0: wrap a request body so a sync cancel aborts the upload
     * mid-stream — the Drive request fails and the partial upload is
     * discarded instead of landing as a half file. The post-call
     * [isCancelled] check covers the case where OkHttp wraps the
     * thrown exception: the upload still never counts as done.
     */
    private fun cancellingBody(body: RequestBody, isCancelled: (() -> Boolean)?): RequestBody {
        if (isCancelled == null) return body
        return object : RequestBody() {
            override fun contentType() = body.contentType()
            override fun contentLength(): Long = body.contentLength()
            override fun writeTo(sink: BufferedSink) {
                val checking = object : ForwardingSink(sink) {
                    override fun write(source: Buffer, byteCount: Long) {
                        if (isCancelled.invoke()) throw SyncCancelledException()
                        super.write(source, byteCount)
                    }
                }
                body.writeTo(checking.buffer())
            }
        }
    }

    private fun uploadFileBytes(
        client: OkHttpClient,
        token: String,
        parentId: String,
        name: String,
        bytes: ByteArray,
        isCancelled: (() -> Boolean)? = null,
    ): Boolean {
        val existingId = findFile(client, token, parentId, name)
        val ok = if (existingId != null) {
            val req = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=media")
                .header("Authorization", "Bearer $token")
                .patch(cancellingBody(bytes.toRequestBody("application/octet-stream".toMediaType()), isCancelled))
                .build()
            runCatching { client.newCall(req).execute().use { it.isSuccessful } }.getOrDefault(false)
        } else {
            val metadata = """{"name":"$name","parents":["$parentId"]}"""
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("metadata", null, metadata.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                .addFormDataPart("media", name, bytes.toRequestBody("application/octet-stream".toMediaType()))
                .build()
            val req = Request.Builder()
                .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
                .header("Authorization", "Bearer $token")
                .post(cancellingBody(multipart, isCancelled))
                .build()
            runCatching { client.newCall(req).execute().use { it.isSuccessful } }.getOrDefault(false)
        }
        if (isCancelled?.invoke() == true) throw SyncCancelledException()
        return ok
    }

    private fun downloadFileBytes(client: OkHttpClient, token: String, fileId: String): ByteArray? {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId?alt=media")
            .header("Authorization", "Bearer $token")
            .build()
        return runCatching {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.bytes()
            }
        }.getOrNull()
    }

    private fun readLocalEntry(filesDir: File, extraFiles: Map<String, ByteArray>, path: String): ByteArray? {
        extraFiles[path]?.let { return it }
        val file = File(filesDir, path)
        if (!file.canonicalFile.path.startsWith(filesDir.canonicalFile.path)) return null
        return if (file.isFile) file.readBytes() else null
    }

    private fun writeLocalEntry(
        filesDir: File,
        onExtraFile: (String, ByteArray) -> Unit,
        path: String,
        bytes: ByteArray,
    ) {
        if (path in setOf("presets.json", "history.json", "authors.json", "settings.json")) {
            onExtraFile(path, bytes)
            return
        }
        val dest = File(filesDir, path)
        if (!dest.canonicalFile.path.startsWith(filesDir.canonicalFile.path)) return
        dest.parentFile?.mkdirs()
        dest.writeBytes(bytes)
    }

    private fun fetchRemoteManifest(
        client: OkHttpClient,
        token: String,
        folderId: String,
    ): SyncManifest.Manifest? {
        val info = findFileInfo(client, token, folderId, SyncManifest.REMOTE_MANIFEST_NAME) ?: return null
        val bytes = downloadFileBytes(client, token, info.id) ?: return null
        return SyncManifest.decode(bytes.toString(Charsets.UTF_8))
    }

    private fun uploadManifest(
        client: OkHttpClient,
        token: String,
        folderId: String,
        manifest: SyncManifest.Manifest,
    ): Boolean = uploadFileBytes(
        client, token, folderId, SyncManifest.REMOTE_MANIFEST_NAME,
        SyncManifest.encode(manifest).toByteArray(Charsets.UTF_8),
    )

    /**
     * Two-way incremental sync (v1.4.0): uploads/downloads ONLY the
     * files whose SHA-256 differs from the other side (per-file
     * uploads into the backup folder, mirroring the manifest paths —
     * no whole ZIP). When both sides changed since the last sync and
     * no [choice] is given, the sync stops and returns the conflict
     * (the UI shows both timestamps/sizes and asks); with a choice
     * it applies it: USE_REMOTE downloads the remote state,
     * USE_LOCAL uploads the local state, MERGE keeps the newer copy
     * of each differing file (core SyncManifest.mergePlan).
     *
     * A v1.3.0 whole-ZIP backup (no manifest yet) is migrated: when
     * the local set is empty it is restored from the ZIP and then
     * re-uploaded per-file; when the local set is non-empty it counts
     * as a both-sides conflict (the user picks). The old ZIP is left
     * in place afterwards — deleting a backup is the user's call.
     *
     * v1.5.0: [onProgress] reports each file (name, index/total,
     * bytes done/total) to the sync screen; [isCancelled] is checked
     * before every file and aborts the in-flight upload mid-stream
     * (the partial upload is discarded). A cancelled sync keeps the
     * files that already finished and records ONLY those in the
     * last-synced manifest, so the next sync continues where this one
     * stopped. [deletePlan] applies the opt-in delete propagation
     * (core DeletePropagation) AFTER the transfers — the plan is
     * computed by [previewDeletePlan] and confirmed by the user before
     * the sync starts; without a confirmed plan, deletions are never
     * applied (v1.4.0 behaviour). Callers that pass nothing
     * (auto-sync after a job) get the old behaviour unchanged.
     */
    fun syncNow(
        context: Context,
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        appVersion: String,
        onExtraFile: (String, ByteArray) -> Unit,
        choice: ConflictChoice? = null,
        onProgress: SyncProgressListener? = null,
        isCancelled: (() -> Boolean)? = null,
        deletePlan: DeletePropagation.Plan? = null,
        /**
         * v1.6.0: auto-merge for auto-sync — when true and both sides
         * changed with no explicit [choice], apply the per-file merge
         * (core AutoMerge: newer-mtime wins) instead of stopping.
         * Unresolvable conflicts (same mtime, different SHA) are
         * deferred to the manual screen and logged. Deletions are
         * STILL never auto-applied (only the manual delete
         * propagation from v1.5.0 deletes). Manual sync passes false
         * (the default) and keeps the conflict dialog.
         *
         * v1.7.0: [perFileDecisions] — the manual screen's per-file
         * picks (path → LOCAL / REMOTE; a conflicted path missing
         * from the map stays deferred, never silently resolved —
         * core PerFileConflict). When non-null and both sides
         * changed with no whole-sync [choice], it applies instead
         * of returning the conflict.
         */
        autoMerge: Boolean = false,
        perFileDecisions: Map<String, PerFileConflict.Side>? = null,
    ): IncrementalResult {
        val syncStartedMillis = System.currentTimeMillis()
        val trigger = if (autoMerge) "auto" else "manual"
        return try {
            val token = accessToken(context) ?: return IncrementalResult(false, "未登录 Google Drive，请先连接")
            val client = OkHttpClient.Builder().build()
            val folderId = ensureBackupFolder(context, client, token)
            val local = SyncManifest.build(filesDir, extraFiles, appVersion)
            val lastSynced = getLastSyncedManifest(context)
            var remote = fetchRemoteManifest(client, token, folderId)
            var legacyTempDir: File? = null
            var legacyExtras = emptyMap<String, ByteArray>()
            if (remote == null) {
                // No manifest yet: maybe a v1.3.0 whole-ZIP backup.
                val legacyId = findFile(client, token, folderId, DriveAuth.BACKUP_FILE_NAME)
                if (legacyId != null) {
                    val bytes = downloadFileBytes(client, token, legacyId)
                    if (bytes != null) {
                        val staged = File(context.cacheDir, "drive-legacy.zip")
                        staged.writeBytes(bytes)
                        val zipManifest = DriveBackup.readManifest(staged)
                        legacyTempDir = File(context.cacheDir, "drive-legacy-restore").apply {
                            deleteRecursively(); mkdirs()
                        }
                        val captured = mutableMapOf<String, ByteArray>()
                        DriveBackup.restoreBackup(staged, legacyTempDir) { name, b -> captured[name] = b }
                        staged.delete()
                        legacyExtras = captured
                        remote = SyncManifest.build(legacyTempDir, captured, zipManifest?.appVersion ?: appVersion)
                    }
                }
            }
            val conflict = SyncManifest.decideConflict(local, remote, lastSynced)
            if (choice == ConflictChoice.USE_REMOTE && remote == null) {
                // Explicit restore with nothing on Drive: never upload.
                return IncrementalResult(false, "Drive 里没有找到备份文件")
            }
            // Decide the transfer lists + resulting manifest first, so
            // the progress tracker knows the totals up front.
            data class Transfer(
                val uploads: List<SyncManifest.Entry>,
                val downloads: List<SyncManifest.Entry>,
                val resultManifest: SyncManifest.Manifest,
                val note: String,
                /** v1.6.0: files resolved by the auto-merge (both sides changed). */
                val mergedPaths: List<String> = emptyList(),
                /** v1.6.0: conflicts the auto-merge deferred. */
                val deferredPaths: List<String> = emptyList(),
                /** v1.6.0: deletions seen but never auto-applied. */
                val skippedDeletionPaths: List<String> = emptyList(),
            )
            val transfer: Transfer? = when (conflict.kind) {
                SyncManifest.ConflictKind.BOTH -> {
                    if (choice == null) {
                        if (perFileDecisions != null) {
                            // v1.7.0: the manual screen's per-file
                            // picks — each conflicted file resolved
                            // by its own choice; undecided files stay
                            // deferred (never silently resolved).
                            val resolved = PerFileConflict.apply(
                                local, remote!!, lastSynced, perFileDecisions,
                            )
                            val decided = PerFileConflict.conflictedFiles(local, remote, lastSynced)
                                .map { it.path }
                                .filter { it !in resolved.deferred.toSet() }
                            val note = buildString {
                                append("已按逐个文件的选择同步")
                                if (resolved.deferred.isNotEmpty()) {
                                    append("；${resolved.deferred.size} 个文件未选，仍是冲突，等你处理")
                                }
                            }
                            Transfer(
                                uploads = resolved.upload,
                                downloads = resolved.download,
                                resultManifest = resolved.mergedManifest,
                                note = note,
                                mergedPaths = decided,
                                deferredPaths = resolved.deferred,
                                skippedDeletionPaths = resolved.skippedDeletions,
                            )
                        } else if (!autoMerge) {
                            return IncrementalResult(
                                false, "本地和 Drive 的备份都变了，请选择用哪一边",
                                conflict = conflict,
                                local = local, remote = remote, lastSynced = lastSynced,
                            )
                        } else {
                        // v1.6.0: auto-sync applies the per-file merge
                        // instead of stopping. Deferred conflicts are
                        // left for the manual screen (recorded in the
                        // history event + the result).
                        val merged = com.lingguang.toolkit.core.drive.AutoMerge
                            .autoMerge(local, remote!!, lastSynced)
                        val bothChangedPaths = (local.byPath().keys intersect remote.byPath().keys)
                            .filter { p ->
                                val le = local.byPath()[p]!!
                                val re = remote.byPath()[p]!!
                                le.sha256 != re.sha256 && p !in merged.deferred
                            }
                        val note = buildString {
                            append("自动同步已合并：保留了两边各自较新的文件")
                            if (merged.deferred.isNotEmpty()) {
                                append("；${merged.deferred.size} 个冲突无法自动合并，已留在同步屏等你处理")
                            }
                        }
                        Transfer(
                            uploads = merged.upload,
                            downloads = merged.download,
                            resultManifest = com.lingguang.toolkit.core.drive.AutoMerge
                                .mergedManifest(local, remote, lastSynced, merged),
                            note = note,
                            mergedPaths = bothChangedPaths,
                            deferredPaths = merged.deferred,
                            skippedDeletionPaths = merged.skippedDeletions,
                        )
                        }
                    } else when (choice) {
                        ConflictChoice.USE_REMOTE -> Transfer(
                            uploads = emptyList(),
                            downloads = SyncManifest.diff(local, remote!!).download,
                            resultManifest = remoteAppliedManifest(local, remote),
                            note = "已用 Drive 的备份覆盖本机",
                        )
                        ConflictChoice.USE_LOCAL -> Transfer(
                            uploads = SyncManifest.diff(local, remote!!).upload,
                            downloads = emptyList(),
                            resultManifest = local,
                            note = "已用本机备份覆盖 Drive",
                        )
                        ConflictChoice.MERGE -> {
                            val merged = SyncManifest.mergePlan(local, remote!!)
                            Transfer(
                                uploads = merged.upload,
                                downloads = merged.download,
                                resultManifest = SyncManifest.mergedManifest(local, remote, merged),
                                note = "已合并：保留了两边各自较新的文件",
                            )
                        }
                    }
                }
                SyncManifest.ConflictKind.REMOTE_ONLY -> Transfer(
                    uploads = emptyList(),
                    downloads = SyncManifest.diff(local, remote!!).download,
                    resultManifest = remoteAppliedManifest(local, remote),
                    note = "已从 Drive 同步",
                )
                SyncManifest.ConflictKind.LOCAL_ONLY -> Transfer(
                    uploads = if (remote == null) {
                        local.entries
                    } else {
                        SyncManifest.diff(local, remote).upload
                    },
                    downloads = emptyList(),
                    resultManifest = local,
                    note = "已同步到 Drive",
                )
                SyncManifest.ConflictKind.NONE -> null
            }
            if (transfer == null) {
                val msg = "已是最新（${local.entries.size} 个文件）"
                recordSync(context, true, msg)
                recordHistory(
                    context, trigger, syncStartedMillis,
                    changes = emptyList(), merged = emptyList(),
                    deferredConflicts = emptyList(), skippedDeletions = emptyList(),
                    ok = true, message = msg,
                )
                return IncrementalResult(true, msg)
            }
            val tracker = SyncProgressTracker(
                totalFiles = transfer.uploads.size + transfer.downloads.size,
                totalBytes = transfer.uploads.sumOf { it.size } + transfer.downloads.sumOf { it.size },
                onProgress = onProgress,
                isCancelled = isCancelled,
            )
            try {
                uploadEntries(client, token, folderId, filesDir, extraFiles, transfer.uploads, tracker)
                downloadEntries(
                    context, client, token, folderId, filesDir, onExtraFile,
                    transfer.downloads, legacyTempDir, legacyExtras, tracker,
                )
                // v1.10.0 hardening: any failed transfer → PARTIAL
                // sync, not the full result manifest. The last-synced
                // manifest becomes baseline + completed transfers
                // only (core SyncManifest.partialManifest — the same
                // rule the cancel path already used), the failed
                // paths are reported by name, and the delete plan is
                // NOT applied on a partial sync (it is re-offered
                // next time). The old code recorded the full result
                // manifest after silently skipping failed files, so
                // the next sync thought they were synced and never
                // retried them.
                if (tracker.failedPaths.isNotEmpty()) {
                    val partial = partialManifest(
                        lastSynced, tracker.completedUploads, tracker.completedDownloads, local,
                    )
                    // v1.11.0: the manifest uploaded to Drive must keep
                    // the remote entries of downloads that did not
                    // complete — those files still exist on Drive, and
                    // dropping their entries would orphan them (the
                    // next sync reads the remote manifest to decide
                    // what to download, so a file missing from it is
                    // never seen and never retried). The locally
                    // recorded last-synced manifest stays the plain
                    // partial manifest: a failed download is NOT
                    // recorded as synced locally.
                    runCatching {
                        uploadManifest(
                            client, token, folderId,
                            partialRemoteManifest(partial, transfer.downloads, tracker, legacyTempDir),
                        )
                    }
                    setLastSyncedManifest(context, partial)
                    val msg = "同步未完成：${tracker.failedPaths.size} 个文件没同步上" +
                        "（${tracker.failedPaths.joinToString("、")}），" +
                        "已同步的文件保留，下次同步会重试这几个"
                    recordSync(context, false, msg)
                    recordHistory(
                        context, trigger, syncStartedMillis,
                        changes = tracker.completedUploads.map {
                            com.lingguang.toolkit.core.drive.SyncHistory.FileChange(it.path, "up", it.size)
                        } + tracker.completedDownloads.map {
                            com.lingguang.toolkit.core.drive.SyncHistory.FileChange(it.path, "down", it.size)
                        },
                        merged = emptyList(), deferredConflicts = emptyList(),
                        skippedDeletions = emptyList(), ok = false, message = msg,
                    )
                    return IncrementalResult(
                        false, msg,
                        uploaded = tracker.completedUploads.size,
                        downloaded = tracker.completedDownloads.size,
                    )
                }
                // Opt-in delete propagation, after the transfers.
                var finalManifest = transfer.resultManifest
                var deletedOnDrive = 0
                var deletedLocally = 0
                if (deletePlan != null && !deletePlan.isEmpty) {
                    tracker.checkCancelled()
                    deletedOnDrive = deleteRemoteEntries(client, token, folderId, deletePlan.deleteOnDrive)
                    deletedLocally = deleteLocalEntries(filesDir, deletePlan.deleteLocally)
                    val deletedPaths = (deletePlan.deleteOnDrive.map { it.path } +
                        deletePlan.deleteLocally.map { it.path }).toSet()
                    finalManifest = SyncManifest.Manifest(
                        transfer.resultManifest.appVersion,
                        transfer.resultManifest.createdMillis,
                        transfer.resultManifest.entries.filter { it.path !in deletedPaths },
                    )
                }
                finishSync(
                    context, client, token, folderId, finalManifest,
                    uploaded = tracker.completedUploads.size,
                    downloaded = tracker.completedDownloads.size,
                    note = transfer.note,
                    deletedOnDrive = deletedOnDrive,
                    deletedLocally = deletedLocally,
                    deleteConflicts = deletePlan?.conflicts?.size ?: 0,
                    trigger = trigger,
                    startedMillis = syncStartedMillis,
                    merged = transfer.mergedPaths,
                    deferredConflicts = transfer.deferredPaths,
                    skippedDeletions = transfer.skippedDeletionPaths,
                    uploadedEntries = tracker.completedUploads,
                    downloadedEntries = tracker.completedDownloads,
                )
            } catch (e: SyncCancelledException) {
                // Keep only the files that actually finished: the
                // last-synced manifest becomes baseline + completed
                // transfers, so the next sync continues from here.
                val partial = partialManifest(
                    lastSynced, tracker.completedUploads, tracker.completedDownloads, local,
                )
                // v1.11.0: same as the failed-transfers branch — the
                // manifest uploaded to Drive keeps the remote entries
                // of downloads that did not complete (in-flight and
                // un-attempted ones included), or those files are
                // orphaned and the next sync never retries them.
                runCatching {
                    uploadManifest(
                        client, token, folderId,
                        partialRemoteManifest(partial, transfer.downloads, tracker, legacyTempDir),
                    )
                }
                setLastSyncedManifest(context, partial)
                val msg = "已取消同步：已完成 ${tracker.doneFiles} 个文件" +
                    "（上传 ${tracker.completedUploads.size}，下载 ${tracker.completedDownloads.size}），" +
                    "已同步的文件保留，下次同步继续"
                recordSync(context, false, msg)
                recordHistory(
                    context, trigger, syncStartedMillis,
                    changes = tracker.completedUploads.map {
                        com.lingguang.toolkit.core.drive.SyncHistory.FileChange(it.path, "up", it.size)
                    } + tracker.completedDownloads.map {
                        com.lingguang.toolkit.core.drive.SyncHistory.FileChange(it.path, "down", it.size)
                    },
                    merged = emptyList(), deferredConflicts = emptyList(),
                    skippedDeletions = emptyList(), ok = false, message = msg,
                )
                IncrementalResult(
                    false, msg,
                    uploaded = tracker.completedUploads.size,
                    downloaded = tracker.completedDownloads.size,
                )
            } finally {
                legacyTempDir?.deleteRecursively()
            }
        } catch (e: Exception) {
            // v1.7.0: the exact failure WITH its cause (exception
            // class + message) — a bare e.message ("null" or a bare
            // HTTP code) is not diagnosable on the phone. The failed
            // run also lands in the sync history, so the history
            // viewer shows what went wrong and when.
            val msg = "同步失败：${e.javaClass.simpleName}: ${e.message ?: "未知错误"}"
            recordSync(context, false, msg)
            recordHistory(
                context, trigger, syncStartedMillis,
                changes = emptyList(), merged = emptyList(),
                deferredConflicts = emptyList(), skippedDeletions = emptyList(),
                ok = false, message = msg,
            )
            IncrementalResult(false, msg)
        }
    }

    /**
     * v1.7.0: upload one file (a scheduled-batch run-log export)
     * into the user's Drive backup folder — reuses the incremental
     * sync's upload path (find-or-replace inside the backup folder).
     * Returns ok=false with the reason when Drive is not set up
     * (not signed in / no client ID): the caller then offers the
     * existing share-as-text instead of failing silently.
     */
    fun uploadLogFile(context: Context, fileName: String, bytes: ByteArray): SyncResult {
        return try {
            val token = accessToken(context)
                ?: return SyncResult(false, "未连接 Google Drive（请先在云同步里连接），可改用分享文本")
            val client = OkHttpClient.Builder().build()
            val folderId = ensureBackupFolder(context, client, token)
            val ok = uploadFileBytes(client, token, folderId, fileName, bytes)
            if (!ok) {
                SyncResult(false, "上传到 Drive 失败（网络或权限原因）")
            } else {
                SyncResult(true, "已上传到 Drive 备份文件夹：$fileName（${bytes.size} B）")
            }
        } catch (e: Exception) {
            SyncResult(false, "上传到 Drive 失败：${e.javaClass.simpleName}: ${e.message ?: "未知错误"}")
        }
    }

    /**
     * v1.5.0: compute the delete-propagation plan BEFORE the sync so
     * the UI can show exactly what will be deleted on each side and
     * ask for confirmation. Returns null when the setting is off, the
     * user is not signed in, there is no backup folder yet, or there
     * is no remote manifest/baseline to compare against — in all of
     * those cases the sync simply never deletes anything.
     */
    fun previewDeletePlan(
        context: Context,
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        appVersion: String,
    ): DeletePropagation.Plan? {
        if (!AppSettings.isDriveDeletePropagationEnabled(context)) return null
        val token = accessToken(context) ?: return null
        val client = OkHttpClient.Builder().build()
        val folderId = getFolderId(context)
        if (folderId.isBlank()) return null
        val local = SyncManifest.build(filesDir, extraFiles, appVersion)
        val remote = fetchRemoteManifest(client, token, folderId) ?: return null
        val lastSynced = getLastSyncedManifest(context)
        return DeletePropagation.plan(local, remote, lastSynced, enabled = true)
    }

    /** The local state after downloading the remote side: the remote
     * manifest plus any local-only files the sync kept. */
    private fun remoteAppliedManifest(
        local: SyncManifest.Manifest,
        remote: SyncManifest.Manifest,
    ): SyncManifest.Manifest {
        val kept = local.entries.filter { e -> remote.byPath()[e.path] == null }
        return SyncManifest.Manifest(
            remote.appVersion, remote.createdMillis,
            (remote.entries + kept).sortedBy { it.path },
        )
    }

    /** Baseline + only the transfers that actually finished (cancel path). */
    private fun partialManifest(
        lastSynced: SyncManifest.Manifest?,
        completedUploads: List<SyncManifest.Entry>,
        completedDownloads: List<SyncManifest.Entry>,
        local: SyncManifest.Manifest,
    ): SyncManifest.Manifest = SyncManifest.partialManifest(
        lastSynced, completedUploads, completedDownloads, local,
    )

    /**
     * v1.11.0: the manifest to upload to Drive after a partial sync
     * (failed transfers, or cancel). It is the partial manifest PLUS
     * the remote entries of every download in [plannedDownloads]
     * that did not complete — in-flight / un-attempted downloads
     * (cancel path) count the same way as failed ones, because
     * anything not completed is still on Drive. Legacy-ZIP restores
     * are excluded: their files live inside the ZIP, not as per-file
     * Drive entries, so keeping their entries would claim files
     * that don't exist. [plannedDownloads] are the sync's planned
     * downloads (remote entries); [tracker] says which completed.
     * (Transfer itself is a local class inside syncNow, so the list
     * is passed instead of the Transfer.)
     */
    private fun partialRemoteManifest(
        partial: SyncManifest.Manifest,
        plannedDownloads: List<SyncManifest.Entry>,
        tracker: SyncProgressTracker,
        legacyTempDir: File?,
    ): SyncManifest.Manifest {
        val pendingDownloads = if (legacyTempDir == null) {
            val done = tracker.completedDownloads.map { it.path }.toSet()
            plannedDownloads.filter { it.path !in done }
        } else {
            emptyList()
        }
        return SyncManifest.partialRemoteManifest(partial, pendingDownloads)
    }

    private fun uploadEntries(
        client: OkHttpClient,
        token: String,
        folderId: String,
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        entries: List<SyncManifest.Entry>,
        tracker: SyncProgressTracker,
    ) {
        for (e in entries) {
            tracker.fileStarted(e.path)
            val bytes = readLocalEntry(filesDir, extraFiles, e.path)
            if (bytes == null) {
                tracker.uploadFailed(e)
                continue
            }
            val parentId = folderForPath(client, token, folderId, e.path)
            if (uploadFileBytes(client, token, parentId, e.path.substringAfterLast('/'), bytes, tracker.isCancelled)) {
                tracker.uploadDone(e)
            } else {
                tracker.uploadFailed(e)
            }
        }
    }

    private fun downloadEntries(
        context: Context,
        client: OkHttpClient,
        token: String,
        folderId: String,
        filesDir: File,
        onExtraFile: (String, ByteArray) -> Unit,
        entries: List<SyncManifest.Entry>,
        legacyTempDir: File?,
        legacyExtras: Map<String, ByteArray>,
        tracker: SyncProgressTracker,
    ) {
        for (e in entries) {
            tracker.fileStarted(e.path)
            val bytes: ByteArray? = if (legacyTempDir != null) {
                readLocalEntry(legacyTempDir, legacyExtras, e.path)
            } else {
                val parentId = folderForPath(client, token, folderId, e.path)
                val info = findFileInfo(client, token, parentId, e.path.substringAfterLast('/'))
                if (info == null) {
                    tracker.downloadFailed(e)
                    continue
                }
                downloadFileBytes(client, token, info.id)
            }
            if (bytes == null) {
                tracker.downloadFailed(e)
                continue
            }
            // A cancel during the download discards the bytes instead
            // of writing a half file locally.
            tracker.checkCancelled()
            writeLocalEntry(filesDir, onExtraFile, e.path, bytes)
            tracker.downloadDone(e)
        }
    }

    /** Delete the given entries' Drive copies (v1.5.0, opt-in only). */
    private fun deleteRemoteEntries(
        client: OkHttpClient,
        token: String,
        folderId: String,
        entries: List<DeletePropagation.DeleteEntry>,
    ): Int {
        var count = 0
        for (e in entries) {
            val parentId = folderForPath(client, token, folderId, e.path)
            val info = findFileInfo(client, token, parentId, e.path.substringAfterLast('/'))
                ?: continue
            if (deleteDriveFile(client, token, info.id)) count++
        }
        return count
    }

    private fun deleteDriveFile(client: OkHttpClient, token: String, fileId: String): Boolean {
        val req = Request.Builder()
            .url("https://www.googleapis.com/drive/v3/files/$fileId")
            .header("Authorization", "Bearer $token")
            .delete()
            .build()
        return runCatching { client.newCall(req).execute().use { it.isSuccessful } }.getOrDefault(false)
    }

    /** Delete the given entries' local copies (v1.5.0, opt-in only). */
    private fun deleteLocalEntries(filesDir: File, entries: List<DeletePropagation.DeleteEntry>): Int {
        var count = 0
        for (e in entries) {
            val file = File(filesDir, e.path)
            if (!file.canonicalFile.path.startsWith(filesDir.canonicalFile.path)) continue
            if (file.isFile && file.delete()) count++
        }
        return count
    }

    private fun finishSync(
        context: Context,
        client: OkHttpClient,
        token: String,
        folderId: String,
        manifest: SyncManifest.Manifest,
        uploaded: Int,
        downloaded: Int,
        note: String,
        deletedOnDrive: Int = 0,
        deletedLocally: Int = 0,
        deleteConflicts: Int = 0,
        /** v1.6.0: history fields — who triggered this sync and what the auto-merge did. */
        trigger: String = "manual",
        startedMillis: Long = System.currentTimeMillis(),
        merged: List<String> = emptyList(),
        deferredConflicts: List<String> = emptyList(),
        skippedDeletions: List<String> = emptyList(),
        uploadedEntries: List<SyncManifest.Entry> = emptyList(),
        downloadedEntries: List<SyncManifest.Entry> = emptyList(),
    ): IncrementalResult {
        uploadManifest(client, token, folderId, manifest)
        setLastSyncedManifest(context, manifest)
        val msg = buildString {
            append("$note：上传 $uploaded 个文件，下载 $downloaded 个文件（共 ${manifest.entries.size} 个）")
            if (deletedOnDrive > 0 || deletedLocally > 0) {
                append("；已删除 Drive 上 $deletedOnDrive 个、本机 $deletedLocally 个文件")
            }
            if (deleteConflicts > 0) {
                append("；$deleteConflicts 个文件一边改过、一边删了，未删除（见同步设置里的说明）")
            }
            if (deferredConflicts.isNotEmpty()) {
                append("；${deferredConflicts.size} 个冲突无法自动合并，已留在同步屏等你处理")
            }
        }
        recordSync(context, true, msg)
        // v1.6.0: every sync (manual or auto) writes a history event
        // with the real files that changed and in which direction.
        recordHistory(
            context, trigger, startedMillis,
            changes = uploadedEntries.map {
                com.lingguang.toolkit.core.drive.SyncHistory.FileChange(it.path, "up", it.size)
            } + downloadedEntries.map {
                com.lingguang.toolkit.core.drive.SyncHistory.FileChange(it.path, "down", it.size)
            },
            merged = merged, deferredConflicts = deferredConflicts,
            skippedDeletions = skippedDeletions, ok = true, message = msg,
        )
        return IncrementalResult(
            true, msg, uploaded = uploaded, downloaded = downloaded,
            deletedOnDrive = deletedOnDrive, deletedLocally = deletedLocally,
            merged = merged, deferredConflicts = deferredConflicts,
            skippedDeletions = skippedDeletions,
        )
    }

    /**
     * v1.6.0: write one sync-history event (both manual and auto
     * syncs). Best-effort — a history write failure must never fail
     * the sync itself.
     */
    private fun recordHistory(
        context: Context,
        trigger: String,
        startedMillis: Long,
        changes: List<com.lingguang.toolkit.core.drive.SyncHistory.FileChange>,
        merged: List<String>,
        deferredConflicts: List<String>,
        skippedDeletions: List<String>,
        ok: Boolean,
        message: String,
    ) {
        runCatching {
            SyncHistoryStore.record(
                context,
                com.lingguang.toolkit.core.drive.SyncHistory.Event(
                    startedMillis = startedMillis,
                    trigger = trigger,
                    changes = changes,
                    merged = merged,
                    deferredConflicts = deferredConflicts,
                    skippedDeletions = skippedDeletions,
                    ok = ok,
                    message = message,
                ),
            )
        }
    }

    /** "从 Drive 恢复" — force USE_REMOTE (the user already confirmed the overwrite). */
    fun restoreFromDrive(
        context: Context,
        filesDir: File,
        extraFiles: Map<String, ByteArray>,
        appVersion: String,
        onExtraFile: (String, ByteArray) -> Unit,
    ): IncrementalResult = syncNow(
        context, filesDir, extraFiles, appVersion, onExtraFile,
        choice = ConflictChoice.USE_REMOTE,
    )
}
